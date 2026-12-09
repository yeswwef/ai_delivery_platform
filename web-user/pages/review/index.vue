<template>
	<view class="page">
		<view class="nav">
			<text class="back" @tap="goBack">‹</text>
			<text class="title">{{ title }}</text>
			<text class="right" v-if="!orderId" @tap="loadList">刷新</text>
		</view>

		<!-- 提交评价 -->
		<block v-if="orderId">
			<view class="card">
				<view class="label">这次体验怎么样？</view>
				<view class="stars">
					<text v-for="n in 5" :key="n" class="star" :class="{ on: n <= star }" @tap="star = n">★</text>
				</view>
				<view class="tags">
					<text v-for="t in tagOptions" :key="t" class="tag" :class="{ on: tags.includes(t) }" @tap="toggleTag(t)">{{ t }}</text>
				</view>
				<textarea class="textarea" v-model="content" maxlength="1000" placeholder="说说菜品、配送、包装怎么样（选填）"></textarea>
				<view class="upload">
					<view class="img" v-for="(img, i) in images" :key="img">
						<image :src="img" mode="aspectFill"></image>
						<text class="del" @tap="removeImage(i)">×</text>
					</view>
					<view class="add" v-if="images.length < 3" @tap="chooseImage">+<text>图片</text></view>
				</view>
				<view class="anon" @tap="anonymous = !anonymous">
					<view class="check" :class="{ on: anonymous }">✓</view>
					<text>匿名评价，商家看不到我的昵称</text>
				</view>
				<button class="submit" :disabled="submitting" @tap="submit">{{ submitting ? '提交中...' : '提交评价' }}</button>
			</view>
		</block>

		<!-- 我的评价列表 -->
		<block v-else>
			<view class="empty" v-if="!list.length && !loading">还没有评价，完成订单后来说说体验吧</view>
			<view class="review" v-for="r in list" :key="r.id">
				<view class="head">
					<image class="avatar" v-if="r.displayAvatar" :src="imgUrl(r.displayAvatar)" mode="aspectFill"></image>
					<view class="avatar txt" v-else>{{ r.displayName ? r.displayName.slice(0,1) : '匿' }}</view>
					<view class="who">
						<view class="name">{{ r.displayName }}</view>
						<view class="time">{{ formatTime(r.createdAt) }}</view>
					</view>
					<view class="st">{{ '★'.repeat(r.star) }}</view>
				</view>
				<view class="content">{{ r.content || '未填写文字评价' }}</view>
				<view class="imgs" v-if="r.images && r.images.length">
					<image v-for="img in r.images" :key="img" :src="imgUrl(img)" mode="aspectFill"></image>
				</view>
				<view class="tags" v-if="r.tags && r.tags.length">
					<text v-for="t in r.tags" :key="t">{{ t }}</text>
				</view>
				<view class="status" v-if="r.status !== 'APPROVED'">{{ r.status === 'PENDING' ? '审核中' : '未通过' }}</view>
				<view class="reply" v-if="r.replyContent">
					<text class="rlabel">商家回复：</text>{{ r.replyContent }}
				</view>
			</view>
		</block>
	</view>
</template>

<script>
	import { baseUrl, fileBaseUrl } from '../../utils/env'
	export default {
		data() {
			return {
				orderId: '',
				storeId: '',
				title: '我的评价',
				star: 5,
				tags: [],
				content: '',
				images: [],
				anonymous: false,
				submitting: false,
				tagOptions: ['味道好', '分量足', '配送快', '包装好', '食材新鲜', '还会再来'],
				list: [],
				loading: false
			}
		},
		onLoad(options) {
			if (options && options.orderId) {
				this.orderId = options.orderId
				this.title = '评价订单'
			} else if (options && options.storeId) {
				this.storeId = options.storeId
				this.title = '店铺评价'
				this.loadList()
			} else {
				this.loadList()
			}
		},
		methods: {
			goBack() {
				uni.navigateBack({ fail: () => uni.reLaunch({ url: '/pages/account/index' }) })
			},
			imgUrl(u) {
				if (!u) return ''
				return /^https?:\/\//.test(u) ? u : (fileBaseUrl + u)
			},
			toggleTag(t) {
				const i = this.tags.indexOf(t)
				if (i >= 0) this.tags.splice(i, 1)
				else this.tags.push(t)
			},
			chooseImage() {
				uni.chooseImage({
					count: 3 - this.images.length,
					sizeType: ['compressed'],
					sourceType: ['album', 'camera'],
					success: res => {
						res.tempFilePaths.forEach(path => this.uploadImage(path))
					}
				})
			},
			uploadImage(path) {
				uni.showLoading({ title: '上传中' })
				uni.uploadFile({
					url: baseUrl + '/user/review/upload',
					filePath: path,
					name: 'file',
					header: { authentication: uni.getStorageSync('token') || '' },
					success: res => {
						try {
							const body = JSON.parse(res.data)
							if (body.code === 1) this.images.push(body.data)
							else uni.showToast({ title: body.msg || '上传失败', icon: 'none' })
						} catch (e) {
							uni.showToast({ title: '上传失败', icon: 'none' })
						}
					},
					fail: () => uni.showToast({ title: '上传失败', icon: 'none' }),
					complete: () => uni.hideLoading()
				})
			},
			removeImage(i) { this.images.splice(i, 1) },
			submit() {
				if (this.submitting) return
				this.submitting = true
				uni.request({
					url: baseUrl + '/user/review',
					method: 'POST',
					header: { authentication: uni.getStorageSync('token') || '' },
					data: {
						orderId: Number(this.orderId),
						star: this.star,
						tags: this.tags,
						content: this.content,
						images: this.images,
						anonymous: this.anonymous
					},
					success: res => {
						if (res.data.code === 1) {
							uni.showToast({ title: '评价成功', icon: 'success' })
							setTimeout(() => uni.reLaunch({ url: '/pages/review/index' }), 800)
						} else {
							uni.showToast({ title: res.data.msg || '提交失败', icon: 'none' })
						}
					},
					fail: () => uni.showToast({ title: '网络异常', icon: 'none' }),
					complete: () => { this.submitting = false }
				})
			},
			loadList() {
				this.loading = true
				const currentStoreId = uni.getStorageSync('currentStoreId') || ''
				const url = this.storeId
					? baseUrl + '/user/review/store?storeId=' + this.storeId
					: baseUrl + '/user/review/my?storeId=' + currentStoreId
				uni.request({
					url,
					header: { authentication: uni.getStorageSync('token') || '' },
					success: res => {
						if (res.data.code === 1) this.list = res.data.data.records || []
					},
					complete: () => { this.loading = false }
				})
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
	.page { min-height: 100vh; background: #f6f6f6; padding-bottom: 40rpx; }
	.nav { height: 88rpx; display: flex; align-items: center; padding: 0 24rpx; background: #fff; position: sticky; top: 0; z-index: 9; }
	.back { font-size: 52rpx; color: #333; width: 60rpx; }
	.title { flex: 1; text-align: center; font-size: 32rpx; font-weight: 600; }
	.right { width: 60rpx; text-align: right; font-size: 24rpx; color: #999; }
	.card { margin: 20rpx; background: #fff; border-radius: 20rpx; padding: 28rpx; }
	.label { font-size: 28rpx; color: #333; margin-bottom: 20rpx; }
	.stars { display: flex; gap: 16rpx; margin-bottom: 24rpx; }
	.star { font-size: 60rpx; color: #e5e5e5; }
	.star.on { color: #f5a623; }
	.tags { display: flex; flex-wrap: wrap; gap: 16rpx; }
	.tag { padding: 10rpx 20rpx; border-radius: 24rpx; background: #f5f5f5; color: #666; font-size: 24rpx; white-space: nowrap; flex: none; }
	.tag.on { background: #fff2d8; color: #c47b00; }
	.textarea { width: 100%; height: 180rpx; margin-top: 24rpx; background: #f8f8f8; border-radius: 16rpx; padding: 20rpx; font-size: 26rpx; box-sizing: border-box; }
	.upload { display: flex; gap: 16rpx; margin-top: 20rpx; }
	.img, .add { width: 150rpx; height: 150rpx; border-radius: 12rpx; overflow: hidden; position: relative; }
	.img image { width: 100%; height: 100%; }
	.del { position: absolute; top: 0; right: 0; width: 40rpx; height: 40rpx; background: rgba(0,0,0,.55); color: #fff; text-align: center; line-height: 40rpx; font-size: 28rpx; }
	.add { border: 2rpx dashed #ddd; display: flex; flex-direction: column; align-items: center; justify-content: center; color: #bbb; font-size: 40rpx; }
	.add text { font-size: 22rpx; }
	.anon { display: flex; align-items: center; gap: 14rpx; margin-top: 24rpx; font-size: 24rpx; color: #666; }
	.check { width: 34rpx; height: 34rpx; border-radius: 50%; border: 2rpx solid #ccc; color: transparent; text-align: center; line-height: 30rpx; font-size: 22rpx; }
	.check.on { background: #f5a623; border-color: #f5a623; color: #fff; }
	.submit { margin-top: 32rpx; background: #f5a623; color: #222; border-radius: 44rpx; font-size: 30rpx; font-weight: 600; }
	.empty { text-align: center; color: #999; font-size: 26rpx; padding: 120rpx 40rpx; }
	.review { margin: 20rpx; background: #fff; border-radius: 20rpx; padding: 26rpx; }
	.head { display: flex; align-items: center; gap: 16rpx; }
	.avatar { width: 64rpx; height: 64rpx; border-radius: 50%; background: #f5a623; color: #222; }
	.avatar.txt { display: flex; align-items: center; justify-content: center; font-weight: 700; }
	.who { flex: 1; }
	.name { font-size: 26rpx; color: #333; font-weight: 600; }
	.time { font-size: 22rpx; color: #999; margin-top: 4rpx; }
	.st { color: #f5a623; font-size: 26rpx; }
	.content { margin-top: 18rpx; font-size: 27rpx; line-height: 1.6; color: #333; }
	.imgs { display: flex; gap: 10rpx; margin-top: 16rpx; }
	.imgs image { width: 170rpx; height: 170rpx; border-radius: 10rpx; }
	.status { margin-top: 12rpx; font-size: 22rpx; color: #c47b00; }
	.reply { margin-top: 16rpx; background: #fafafa; border-radius: 12rpx; padding: 16rpx; font-size: 25rpx; color: #555; line-height: 1.6; }
	.rlabel { color: #c47b00; }
</style>
