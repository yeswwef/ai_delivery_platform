<template>
	<view class="tabbar">
		<view
			v-for="(item, index) in tabs"
			:key="index"
			class="tab"
			:class="{ on: active === index, off: active !== index, ai: index === 2 }"
			@click="handleTap(index)"
		>
			<view v-if="index === 2" class="ai-circle">
				<image class="ai-img" src="/static/home/icons/tab-ai-white.png" mode="aspectFit" />
			</view>
			<image v-else class="ic-img" :src="item.icon" mode="aspectFit" />
			<text class="label">{{ item.label }}</text>
		</view>
	</view>
</template>

<script>
	export default {
		name: 'TabBar',
		props: {
			active: {
				type: Number,
				default: 0
			}
		},
		data() {
			return {
				tabs: [
					{ label: '首页', icon: '/static/home/icons/line-home.png', path: '/pages/home/index' },
					{ label: '团购', icon: '/static/home/icons/line-group.png', path: '/pages/group/index' },
					{ label: 'AI 管家', icon: '/static/home/icons/tab-ai-white.png', path: '/pages/ai/index' },
					{ label: '点评', icon: '/static/home/icons/line-review.png', path: '/pages/review/feed' },
					{ label: '我的', icon: '/static/home/icons/line-my.png', path: '/pages/account/index' }
				]
			}
		},
		methods: {
			handleTap(index) {
				if (index === this.active) return
				uni.reLaunch({ url: this.tabs[index].path })
			}
		}
	}
</script>

<style lang="scss" scoped>
	.tabbar {
		position: fixed;
		left: 0;
		right: 0;
		bottom: 0;
		z-index: 99;
		height: 118rpx;
		padding: 8rpx 12rpx calc(8rpx + env(safe-area-inset-bottom));
		background: #fff;
		display: flex;
		align-items: flex-end;
		justify-content: space-around;
		box-shadow: 0 -6rpx 24rpx rgba(31, 36, 48, .06);
	}
	.tab {
		flex: 1;
		height: 100rpx;
		display: flex;
		flex-direction: column;
		align-items: center;
		justify-content: center;
		color: #8a909c;
		font-size: 20rpx;
	}
	.tab .ic-img {
		width: 42rpx;
		height: 42rpx;
		margin-bottom: 4rpx;
	}
	.tab.off .ic-img { opacity: .38; }
	.tab .label {
		font-size: 20rpx;
		line-height: 1.2;
	}
	.tab.on {
		color: #1f2430;
		font-weight: 700;
	}
	.tab.ai {
		position: relative;
		padding-top: 0;
	}
	.ai-circle {
		width: 88rpx;
		height: 88rpx;
		margin-top: -34rpx;
		border-radius: 50%;
		background: linear-gradient(135deg, #7c6cff, #5b4fe0);
		color: #fff;
		font-size: 38rpx;
		display: flex;
		align-items: center;
		justify-content: center;
		box-shadow: 0 10rpx 24rpx rgba(91, 79, 224, .35);
		margin-bottom: 4rpx;
	}
	.ai-img { width: 50rpx; height: 50rpx; }
	.tab.ai .label {
		color: #5b4fe0;
		font-weight: 700;
	}
</style>
