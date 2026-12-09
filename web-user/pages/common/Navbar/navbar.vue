<template>
	<view class="navBar">
		<!-- 个人中心 -->
		<view @click="myCenterFun" class="person-box" :style="{top:ht + 'px'}">
			<text class="back-home" @click.stop="goHome">‹</text>
			<image class="test_image" src="../../../static/center.png"></image>
			<span class="person-title">个人中心</span>
		</view>
		<image class="index_bg" src="../../../static/bg.png"></image>
		<!-- <view class="leftNav" >
			<image class="logo" src="/static/logo.png"></image>
		</view> -->
	</view>
</template>

<script>
export default {
	computed: {
		// ht: function () {
		// 	let res = uni.getMenuButtonBoundingClientRect()
		// 	let num = 24
		// 	if(/iPhone.*/.test(uni.getSystemInfoSync().model)){
		// 		 num = res.top * 1.6
		// 	} else {
		// 		num = res.top * 2
		// 	}
		// 	return num
		// }
		ht: function () {
			// #ifdef H5
			// H5 没有微信胶囊按钮，固定在安全区下方
			return 8
			// #endif
			// #ifndef H5
			let res = uni.getMenuButtonBoundingClientRect()
			return res.top + 5
			// #endif
		}
	},
	methods: {
		myCenterFun () {
			uni.navigateTo({
				url: '/pages/my/my'
			})
		},
		goHome () {
			const pages = getCurrentPages()
			if (pages.length > 1) {
				uni.navigateBack()
			} else {
				uni.reLaunch({ url: '/pages/home/index' })
			}
		}
	}
}
</script>

<style src="./navbar.scss" lang="scss"></style>
