<template>
	<view class="login-screen">
		<view class="brand">
			<view class="logo">真</view>
			<view class="brand-title">真香外卖</view>
			<view class="brand-sub">点餐 · 团购 · AI 管家</view>
		</view>

		<view class="login-card">
			<view class="tabs">
				<view class="tab" :class="{ on: mode === 'login' }" @click="mode = 'login'">登录</view>
				<view class="tab" :class="{ on: mode === 'register' }" @click="mode = 'register'">注册</view>
			</view>

			<view class="field">
				<text class="label">账号</text>
				<input class="input" v-model="username" placeholder="请输入账号（3-30 位）" />
			</view>
			<view class="field">
				<text class="label">密码</text>
				<input class="input" v-model="password" password placeholder="请输入密码（至少 3 位）" />
			</view>
			<view class="field" v-if="mode === 'login'">
				<text class="label">验证码</text>
				<view class="captcha-row">
					<input class="input captcha-input" v-model="captchaCode" maxlength="4" placeholder="请输入验证码" />
					<image class="captcha-img" :src="captchaImg" mode="aspectFill" @click="loadCaptcha"></image>
				</view>
			</view>
			<view class="field" v-if="mode === 'register'">
				<text class="label">昵称</text>
				<input class="input" v-model="nickName" placeholder="可选，默认使用账号" />
			</view>

			<button class="submit" :loading="loading" @click="submit">
				{{ mode === 'login' ? '登录' : '注册并登录' }}
			</button>

			<view class="hint">
				<text v-if="mode === 'login'">还没有账号？</text>
				<text v-else>已有账号？</text>
				<text class="link" @click="mode = mode === 'login' ? 'register' : 'login'">
					{{ mode === 'login' ? '立即注册' : '去登录' }}
				</text>
			</view>

			<view class="demo">演示账号：demo / 123456</view>
		</view>

		<view class="footer">登录后你的订单、优惠券和 AI 对话都会按账号保存</view>
	</view>
</template>

<script>
	import { userPasswordLogin, userRegister, userCaptcha } from '../api/api'

	export default {
		data() {
			return {
				mode: 'login',
				username: '',
				password: '',
				nickName: '',
				captchaKey: '',
				captchaImg: '',
				captchaCode: '',
				loading: false
			}
		},
		onLoad() {
			this.loadCaptcha()
		},
		methods: {
			async loadCaptcha() {
				try {
					const res = await userCaptcha()
					const data = (res && res.data) || {}
					this.captchaKey = data.key || ''
					this.captchaImg = data.image || ''
					this.captchaCode = ''
				} catch (e) {
					this.captchaImg = ''
				}
			},
			async submit() {
				const username = (this.username || '').trim()
				const password = this.password || ''
				if (username.length < 3) return uni.showToast({ title: '账号至少 3 位', icon: 'none' })
				if (password.length < 3) return uni.showToast({ title: '密码至少 3 位', icon: 'none' })
				if (this.mode === 'login' && (this.captchaCode || '').length !== 4) {
					return uni.showToast({ title: '请输入 4 位验证码', icon: 'none' })
				}
				this.loading = true
				try {
					const res = this.mode === 'login'
						? await userPasswordLogin({
							username,
							password,
							captchaKey: this.captchaKey,
							captchaCode: this.captchaCode
						})
						: await userRegister({ username, password, nickName: this.nickName })
					const data = (res && res.data) || {}
					if (!data.token) throw new Error('登录失败')
					this.$store.commit('setToken', data.token)
					this.$store.commit('setUserId', data.id)
					this.$store.commit('setBaseUserInfo', {
						id: data.id,
						nickName: data.name || username,
						username: data.username || username,
						phone: data.phone || '',
						avatar: data.avatar || ''
					})
					uni.reLaunch({ url: '/pages/home/index' })
				} catch (e) {
					uni.showToast({ title: (e && (e.msg || e.message)) || '账号或密码错误', icon: 'none' })
					if (this.mode === 'login') this.loadCaptcha()
				} finally {
					this.loading = false
				}
			}
		}
	}
</script>

<style lang="scss">
	.login-screen {
		min-height: 100vh;
		background: linear-gradient(160deg, #ffd54a 0%, #ffc200 42%, #f7f8fa 42%, #f7f8fa 100%);
		padding: 120rpx 44rpx 40rpx;
		box-sizing: border-box;
	}
	.brand { text-align: center; margin-bottom: 58rpx; }
	.logo {
		width: 108rpx; height: 108rpx; border-radius: 30rpx; background: #1f2937; color: #ffc200;
		font-size: 58rpx; font-weight: 800; line-height: 108rpx; margin: 0 auto 20rpx;
	}
	.brand-title { font-size: 48rpx; font-weight: 800; color: #1f2937; }
	.brand-sub { margin-top: 10rpx; font-size: 23rpx; color: #6b5a20; }
	.login-card {
		background: #fff; border-radius: 30rpx; padding: 36rpx 34rpx 34rpx;
		box-shadow: 0 18rpx 50rpx rgba(31,41,55,.10);
	}
	.tabs { display: flex; border-bottom: 1px solid #f1f2f4; margin-bottom: 30rpx; }
	.tab { flex: 1; text-align: center; padding: 16rpx 0 22rpx; font-size: 28rpx; color: #9ca3af; position: relative; }
	.tab.on { color: #1f2937; font-weight: 800; }
	.tab.on::after { content: ''; position: absolute; left: 50%; bottom: -1px; transform: translateX(-50%); width: 48rpx; height: 5rpx; background: #ffc200; border-radius: 4rpx; }
	.field { margin-bottom: 24rpx; }
	.label { display: block; font-size: 22rpx; color: #6b7280; margin-bottom: 10rpx; }
	.input { height: 88rpx; background: #f6f7f9; border-radius: 18rpx; padding: 0 24rpx; font-size: 27rpx; color: #1f2937; }
	.captcha-row { display: flex; align-items: center; gap: 16rpx; }
	.captcha-input { flex: 1; }
	.captcha-img { width: 240rpx; height: 88rpx; border-radius: 14rpx; background: #fff7e6; flex: 0 0 240rpx; }
	.submit {
		margin-top: 12rpx; height: 90rpx; line-height: 90rpx; border-radius: 45rpx;
		background: #ffc200; color: #1f2937; font-size: 29rpx; font-weight: 800;
	}
	.hint { text-align: center; margin-top: 24rpx; font-size: 22rpx; color: #9ca3af; }
	.link { color: #b88600; margin-left: 6rpx; }
	.demo { margin-top: 26rpx; text-align: center; font-size: 20rpx; color: #b0b5bd; }
	.footer { margin-top: 34rpx; text-align: center; font-size: 20rpx; color: #9ca3af; line-height: 1.6; }
</style>
