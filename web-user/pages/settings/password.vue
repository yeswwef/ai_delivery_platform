<template>
	<view class="pwd-screen">
		<view class="pwd-nav">
			<text class="back" @click="goBack">‹</text>
			<text class="title">修改密码</text>
			<text class="placeholder"></text>
		</view>

		<view class="pwd-card">
			<view class="field">
				<text class="label">原密码</text>
				<input class="input" password v-model="oldPassword" placeholder="请输入当前密码" maxlength="30" />
			</view>
			<view class="field">
				<text class="label">新密码</text>
				<input class="input" password v-model="newPassword" placeholder="至少 6 位" maxlength="30" />
			</view>
			<view class="field">
				<text class="label">确认新密码</text>
				<input class="input" password v-model="confirmPassword" placeholder="再次输入新密码" maxlength="30" />
			</view>
		</view>

		<button class="submit" :disabled="submitting" @click="submit">{{ submitting ? '提交中…' : '确认修改' }}</button>
		<view class="tip">修改成功后需要重新登录。</view>
	</view>
</template>

<script>
	import { userChangePassword } from '../api/api'

	export default {
		data() {
			return {
				oldPassword: '',
				newPassword: '',
				confirmPassword: '',
				submitting: false
			}
		},
		methods: {
			goBack() {
				uni.navigateBack({ delta: 1 })
			},
			async submit() {
				if (!this.oldPassword) return uni.showToast({ title: '请输入原密码', icon: 'none' })
				if (!this.newPassword || this.newPassword.length < 6) {
					return uni.showToast({ title: '新密码至少 6 位', icon: 'none' })
				}
				if (this.newPassword !== this.confirmPassword) {
					return uni.showToast({ title: '两次新密码不一致', icon: 'none' })
				}
				this.submitting = true
				try {
					await userChangePassword({ oldPassword: this.oldPassword, newPassword: this.newPassword })
					uni.showToast({ title: '密码已修改，请重新登录', icon: 'none' })
					setTimeout(() => {
						this.$store.commit('setToken', '')
						this.$store.commit('setBaseUserInfo', {})
						this.$store.commit('setUserId', null)
						uni.reLaunch({ url: '/pages/login/index' })
					}, 900)
				} catch (e) {
					uni.showToast({ title: (e && e.msg) || '修改失败', icon: 'none' })
				} finally {
					this.submitting = false
				}
			}
		}
	}
</script>

<style lang="scss">
	.pwd-screen { min-height: 100vh; background: #f5f6f8; }
	.pwd-nav { height: 96rpx; display: flex; align-items: center; justify-content: space-between; padding: 0 30rpx; background: #fff; border-bottom: 1rpx solid #f0f0f0; }
	.pwd-nav .back { font-size: 50rpx; color: #333; width: 60rpx; }
	.pwd-nav .title { font-size: 34rpx; font-weight: 700; color: #222; }
	.pwd-nav .placeholder { width: 60rpx; }
	.pwd-card { margin: 24rpx; background: #fff; border-radius: 20rpx; padding: 0 30rpx; }
	.field { padding: 28rpx 0; border-bottom: 1rpx solid #f5f5f5; }
	.field:last-child { border-bottom: none; }
	.field .label { display: block; font-size: 26rpx; color: #888; margin-bottom: 14rpx; }
	.field .input { height: 72rpx; background: #f6f7f9; border-radius: 12rpx; padding: 0 20rpx; font-size: 30rpx; }
	.submit { margin: 40rpx 30rpx 0; height: 92rpx; line-height: 92rpx; border-radius: 46rpx; background: #f5a623; color: #1f2937; font-size: 32rpx; font-weight: 700; border: none; }
	.submit[disabled] { opacity: .6; }
	.tip { text-align: center; font-size: 24rpx; color: #999; margin-top: 22rpx; }
</style>
