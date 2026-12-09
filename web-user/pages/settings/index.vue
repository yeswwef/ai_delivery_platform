<template>
	<view class="set-screen">
		<view class="set-nav">
			<text class="back" @click="goBack">‹</text>
			<text class="title">设置</text>
			<text class="placeholder"></text>
		</view>

		<view class="set-card">
			<view class="set-item" @click="chooseAvatar">
				<text class="label">头像</text>
				<image v-if="avatarUrl" :src="avatarUrl" class="avatar" mode="aspectFill"></image>
				<view v-else class="avatar">{{ initial }}</view>
				<text class="arrow">›</text>
			</view>
			<view class="set-item" @click="openNickname">
				<text class="label"><image class="ico-img" src="/static/home/3d/pencil.png" mode="aspectFit" /> 昵称</text>
				<text class="value">{{ user.nickName || user.name || '-' }}</text>
				<text class="arrow">›</text>
			</view>
			<view class="set-item">
				<text class="label">手机号</text>
				<text class="value">{{ user.phone || '未绑定' }}</text>
				<text class="arrow muted">›</text>
			</view>
			<view class="set-item">
				<text class="label"><image class="ico-img" src="/static/home/3d/file.png" mode="aspectFit" /> 账号</text>
				<text class="value">{{ user.username || '-' }}</text>
				<text class="arrow muted">›</text>
			</view>
		</view>

		<view class="set-card">
			<view class="set-item" @click="goPassword">
				<text class="label"><image class="ico-img" src="/static/home/3d/lock.png" mode="aspectFit" /> 修改密码</text>
				<text class="arrow">›</text>
			</view>
			<view class="set-item" @click="goAddress">
				<text class="label"><image class="ico-img" src="/static/home/3d/map-pin.png" mode="aspectFit" /> 收货地址</text>
				<text class="value">{{ addressTip }}</text>
				<text class="arrow">›</text>
			</view>
			<view class="set-item">
				<text class="label"><image class="ico-img" src="/static/home/3d/bell.png" mode="aspectFit" /> 消息通知</text>
				<switch :checked="notifyEnabled" color="#f5a623" @change="toggleNotify" />
			</view>
		</view>

		<view class="set-card">
			<view class="set-item" @click="clearCache">
				<text class="label"><image class="ico-img" src="/static/home/3d/trash-can.png" mode="aspectFit" /> 清除缓存</text>
				<text class="value">{{ cacheSize }}</text>
				<text class="arrow">›</text>
			</view>
			<view class="set-item" @click="about">
				<text class="label"><image class="ico-img" src="/static/home/3d/file.png" mode="aspectFit" /> 关于真香外卖</text>
				<text class="value">v1.0.0</text>
				<text class="arrow">›</text>
			</view>
		</view>

		<view class="set-card">
			<view class="set-item" @click="switchAccount">
				<text class="label">切换账号</text>
				<text class="arrow">›</text>
			</view>
			<view class="set-item" @click="logout">
				<text class="label danger"><image class="ico-img" src="/static/home/3d/lock.png" mode="aspectFit" /> 退出登录</text>
				<text class="arrow">›</text>
			</view>
		</view>

		<view class="modal-mask" v-if="nickEditing" @click="nickEditing = false">
			<view class="modal" @click.stop>
				<view class="modal-title">修改昵称</view>
				<input class="modal-input" v-model="nickInput" maxlength="20" placeholder="请输入新的昵称" />
				<view class="modal-actions">
					<text class="cancel" @click="nickEditing = false">取消</text>
					<text class="confirm" @click="saveNickname">保存</text>
				</view>
			</view>
		</view>
	</view>
</template>

<script>
	import { userGetProfile, userUpdateProfile } from '../api/api'
	import { fileBaseUrl } from '../../utils/env'

	export default {
		data() {
			return {
				user: {},
				nickEditing: false,
				nickInput: '',
				notifyEnabled: true,
				cacheSize: '0KB',
				addressTip: ''
			}
		},
		computed: {
			initial() {
				const name = this.user.nickName || this.user.name || this.user.username || '真香'
				return name.slice(0, 1)
			},
			avatarUrl() {
				const a = this.user.avatar || ''
				if (!a) return ''
				return /^https?:\/\//.test(a) ? a : (fileBaseUrl + a)
			}
		},
		onShow() {
			if (!this.$store.state.token) {
				uni.reLaunch({ url: '/pages/login/index' })
				return
			}
			this.user = Object.assign({}, this.$store.state.baseUserInfo || {})
			this.loadProfile()
			this.notifyEnabled = uni.getStorageSync('notifyEnabled') !== false
			this.cacheSize = this.readCacheSize()
			const address = uni.getStorageSync('defaultAddress')
			this.addressTip = address && address.address ? '已设置' : ''
		},
		methods: {
			async loadProfile() {
				try {
					const res = await userGetProfile()
					const d = res.data || {}
					this.user = {
						id: d.id,
						nickName: d.name || d.nickName || '',
						name: d.name || '',
						username: d.username || '',
						phone: d.phone || '',
						avatar: d.avatar || ''
					}
					this.$store.commit('setBaseUserInfo', this.user)
				} catch (e) {
					// 保留本地缓存资料
				}
			},
			goBack() {
				uni.navigateBack({ delta: 1 })
			},
			chooseAvatar() {
				uni.chooseImage({
					count: 1,
					sizeType: ['compressed'],
					success: (res) => {
						const path = res.tempFilePaths && res.tempFilePaths[0]
						if (!path) return
						const token = this.$store.state.token || uni.getStorageSync('token')
						uni.uploadFile({
							url: '/api/user/user/avatar',
							filePath: path,
							name: 'file',
							header: { authentication: token },
							success: (up) => {
								try {
									const body = JSON.parse(up.data)
									if (body.code === 1 && body.data && body.data.avatar) {
										this.user = Object.assign({}, this.user, { avatar: body.data.avatar })
										this.$store.commit('setBaseUserInfo', this.user)
										uni.showToast({ title: '头像已更新', icon: 'success' })
									} else {
										uni.showToast({ title: body.msg || '上传失败', icon: 'none' })
									}
								} catch (e) {
									uni.showToast({ title: '上传失败', icon: 'none' })
								}
							},
							fail: () => uni.showToast({ title: '上传失败', icon: 'none' })
						})
					}
				})
			},
			openNickname() {
				this.nickInput = this.user.nickName || this.user.name || ''
				this.nickEditing = true
			},
			async saveNickname() {
				const name = (this.nickInput || '').trim()
				if (!name) {
					uni.showToast({ title: '昵称不能为空', icon: 'none' })
					return
				}
				try {
					uni.showLoading({ title: '保存中', mask: true })
					const res = await userUpdateProfile({
						name,
						phone: this.user.phone || '',
						avatar: this.user.avatar || ''
					})
					const data = res.data || {}
					this.user = Object.assign({}, this.user, {
						nickName: data.name || name,
						name: data.name || name,
						phone: data.phone || this.user.phone,
						username: data.username || this.user.username
					})
					this.$store.commit('setBaseUserInfo', this.user)
					this.nickEditing = false
					uni.showToast({ title: '昵称已更新', icon: 'success' })
				} catch (e) {
					uni.showToast({ title: (e && e.msg) || '保存失败', icon: 'none' })
				} finally {
					uni.hideLoading()
				}
			},
			goPassword() {
				uni.navigateTo({ url: '/pages/settings/password' })
			},
			goAddress() {
				this.$store.commit('setAddressBackUrl', '/pages/settings/index')
				uni.navigateTo({ url: '/pages/address/address' })
			},
			toggleNotify(e) {
				this.notifyEnabled = e.detail.value
				uni.setStorageSync('notifyEnabled', this.notifyEnabled)
			},
			clearCache() {
				uni.showModal({
					title: '清除缓存',
					content: '不会清除登录状态、订单和聊天记录，只清理本地临时数据。',
					success: (r) => {
						if (!r.confirm) return
						const token = uni.getStorageSync('token')
						const userId = uni.getStorageSync('userId')
						const userInfo = uni.getStorageSync('userInfo')
						try { uni.clearStorageSync() } catch (e) {}
						if (token) uni.setStorageSync('token', token)
						if (userId) uni.setStorageSync('userId', userId)
						if (userInfo) uni.setStorageSync('userInfo', userInfo)
						this.cacheSize = '0KB'
						uni.showToast({ title: '缓存已清理', icon: 'success' })
					}
				})
			},
			readCacheSize() {
				try {
					return (JSON.stringify(uni.getStorageInfoSync().keys || []).length / 1024).toFixed(1) + 'KB'
				} catch (e) {
					return '0KB'
				}
			},
			about() {
				uni.showModal({
					title: '真香外卖',
					content: 'AI Native 外卖平台\n版本 v1.0.0\n点餐、团购、AI 管家、售后一站式。',
					showCancel: false
				})
			},
			switchAccount() {
				uni.showModal({
					title: '切换账号',
					content: '切换后需要重新登录，当前账号的订单和聊天记录仍会保留。',
					success: (r) => {
						if (!r.confirm) return
						this.clearLogin()
					}
				})
			},
			logout() {
				uni.showModal({
					title: '退出登录',
					content: '退出后订单、优惠券和 AI 对话仍保存在当前账号。',
					success: (r) => {
						if (!r.confirm) return
						this.clearLogin()
					}
				})
			},
			clearLogin() {
				this.$store.commit('setToken', '')
				this.$store.commit('setBaseUserInfo', {})
				this.$store.commit('setUserId', null)
				uni.reLaunch({ url: '/pages/login/index' })
			}
		}
	}
</script>

<style lang="scss">
	.set-screen { min-height: 100vh; background: #f5f6f8; padding-bottom: 60rpx; }
	.set-nav { height: 96rpx; display: flex; align-items: center; justify-content: space-between; padding: 0 30rpx; background: #fff; border-bottom: 1rpx solid #f0f0f0; }
	.set-nav .back { font-size: 50rpx; color: #333; width: 60rpx; }
	.set-nav .title { font-size: 34rpx; font-weight: 700; color: #222; }
	.set-nav .placeholder { width: 60rpx; }
	.set-card { margin: 24rpx 24rpx 0; background: #fff; border-radius: 20rpx; overflow: hidden; }
	.set-item { min-height: 104rpx; display: flex; align-items: center; padding: 0 30rpx; border-bottom: 1rpx solid #f5f5f5; }
	.set-item:last-child { border-bottom: none; }
	.set-item .label { flex: 1; font-size: 31rpx; color: #222; display: flex; align-items: center; }
	.set-item .label .ico { width: 46rpx; font-size: 30rpx; margin-right: 8rpx; text-align: center; }
	.ico-img { width: 38rpx; height: 38rpx; margin-right: 8rpx; vertical-align: -10rpx; filter: saturate(.86) brightness(1.04) contrast(.96); }
	.set-item .value { font-size: 28rpx; color: #888; margin-right: 12rpx; max-width: 360rpx; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
	.set-item .arrow { font-size: 38rpx; color: #ccc; }
	.set-item .arrow.muted { color: #e5e5e5; }
	.set-item .danger { color: #e54d42; }
	.set-item .avatar { width: 76rpx; height: 76rpx; border-radius: 50%; background: #f5a623; color: #1f2937; font-size: 32rpx; font-weight: 800; display: flex; align-items: center; justify-content: center; margin-right: 12rpx; }
	.modal-mask { position: fixed; left: 0; right: 0; top: 0; bottom: 0; background: rgba(0,0,0,.45); display: flex; align-items: center; justify-content: center; z-index: 99; }
	.modal { width: 600rpx; background: #fff; border-radius: 24rpx; padding: 36rpx 32rpx 0; }
	.modal-title { font-size: 34rpx; font-weight: 700; text-align: center; color: #222; margin-bottom: 24rpx; }
	.modal-input { height: 84rpx; background: #f6f7f9; border-radius: 12rpx; padding: 0 20rpx; font-size: 30rpx; }
	.modal-actions { display: flex; border-top: 1rpx solid #f0f0f0; margin-top: 30rpx; }
	.modal-actions text { flex: 1; height: 96rpx; line-height: 96rpx; text-align: center; font-size: 32rpx; }
	.modal-actions .cancel { color: #888; border-right: 1rpx solid #f0f0f0; }
	.modal-actions .confirm { color: #f5a623; font-weight: 700; }
</style>
