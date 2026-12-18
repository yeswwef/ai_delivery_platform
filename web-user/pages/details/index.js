
import {
	getOrderDetail,
	repetitionOrder,
	delShoppingCart,
	reminderOrder,
	cancelOrder,
	applyOrderRefund,
	orderRefundStatus,
	getOrderDelivery,
} from '../api/api.js'
import { mapState, mapMutations } from 'vuex'
import { baseUrl } from '../../utils/env'
import { call } from '@/utils/index.js'
import Status from './components/status.vue'//订单状态
import OrderDetail from "./components/orderDetail.vue" //菜品详情
import DeliveryInfo from "./components/deliveryInfo.vue" //配送信息
import OrderInfo from "./components/orderInfo.vue" //订单信息

export default {
	data() {
		return {
			showDisplay: false,
			rocallTime: '',
			textTip: '',
			showConfirm: false,
			orderDetailsData: {},
			timeout: false,
			isOvertime: false,
			orderId: null,
			activeRadio: 0,
			time: null,
			isPayment: false,
			times: null,
			phone: "",
			refundInfo: null,
			refundTimer: null,
			lastRefundStatus: null,
			deliveryProgress: null,
			deliveryTimer: null
		}
	},

	computed: {
		orderListDataes: function () {
			return this.orderListData()
		},

		// // 处理订单详情列表
		orderDataes: function () {
			let testList = []
			if (this.showDisplay === false) {
				if (this.orderListDataes.length > 2) {
					for (var i = 0; i < 2; i++) {
						testList.push(this.orderListDataes[i])
					}
				} else {
					testList = this.orderListDataes
				}
				return testList
			} else {
				return this.orderListDataes
			}
		}
	},
	//   组件
	components: { Status, OrderDetail, DeliveryInfo, OrderInfo },
	onLoad(options) {
		this.getBaseData(options.orderId)
	},
	onShow() {
		// 返回页面或停留时刷新订单/配送/退款状态，避免骑手送达后仍显示旧状态
		if (this.orderDetailsData && this.orderDetailsData.id) {
			this.getBaseData(this.orderDetailsData.id)
		}
	},
	onUnload() {
		if (this.refundTimer) { clearInterval(this.refundTimer); this.refundTimer = null }
		if (this.deliveryTimer) { clearInterval(this.deliveryTimer); this.deliveryTimer = null }
	},

	methods: {
		...mapMutations(['setOrderData', 'initdishListMut']),
		...mapState(['shopInfo', 'orderListData', 'shopPhone', 'orderData']),
		// 获取订单详情
		getBaseData(id) {
			getOrderDetail(id).then(res => {
				if (res.code === 1) {
					this.orderDetailsData = res.data
					this.initdishListMut(this.orderDetailsData.orderDetailList)
					this.loadRefund(id)
					this.loadDelivery(id)
					if (this.deliveryTimer) { clearInterval(this.deliveryTimer); this.deliveryTimer = null }
					if (this.orderDetailsData.status >= 2 && this.orderDetailsData.status <= 4) {
						this.deliveryTimer = setInterval(() => this.refreshOrder(id), 5000)
					}
					if (this.orderDetailsData.status === 1) {
						this.runTimeBack(this.orderDetailsData.orderTime)
					}
				}
			})
		},
		// 定时刷新订单状态/配送进度/退款状态（骑手送达后自动显示订单已完成）
		refreshOrder(id) {
			getOrderDetail(id).then(res => {
				if (res && res.code === 1 && res.data) {
					const status = res.data.status
					this.orderDetailsData = res.data
					this.loadRefund(id)
					this.loadDelivery(id)
					if (status < 2 || status > 4) {
						if (this.deliveryTimer) { clearInterval(this.deliveryTimer); this.deliveryTimer = null }
					}
					if (status === 1) {
						this.runTimeBack(res.data.orderTime)
					}
				}
			}).catch(() => {})
		},

		// 订单配送进度（骑手端）
		loadDelivery(id) {
			getOrderDelivery(id).then(res => {
				if (res && res.code === 1 && res.data) {
					this.deliveryProgress = res.data
					if (![1, 2, 3, 4].includes(Number(res.data.state)) && this.deliveryTimer) {
						clearInterval(this.deliveryTimer)
						this.deliveryTimer = null
					}
				}
			}).catch(() => {})
		},
		// 催单
		handleReminder(val) {
			reminderOrder(val.id).then(res => {
				if (res.code === 1) {
					this.showConfirm = true
					this.textTip = '您的催单信息已发出！'
					this.$refs.status.$refs.commonPopup.open(val.type)
					this.orderId = val.id
				}
			})
		},
		// 取消订单接口
		cancel(type, obj) {
			cancelOrder(obj.id).then(res => {
				if (res.code === 1) {
					// 先本地立即更新，避免用户必须退出重进才看到状态
					this.orderDetailsData.status = 6
					this.orderDetailsData.payStatus = obj.status === 2 ? 2 : this.orderDetailsData.payStatus
					this.orderDetailsData.refundStatus = 1
					this.refundInfo = { status: 'APPROVED' }
					this.timeout = true
					this.isPayment = true
					this.showConfirm = true
					this.textTip = obj.status === 2 ? '订单已取消并退款！' : '您的订单已取消！'
					this.orderId = obj.id
					uni.showToast({ title: this.textTip, icon: 'none' })
					// 再拉一次服务端，保证金额/退款记录一致
					setTimeout(() => this.getBaseData(obj.id), 300)
				}
			})
		},
		// 取消订单
		handleCancel(val) {
			if (val.obj.status === 2) {
				this.cancel(val.type, val.obj)
				return
			}
			if (val.obj.status === 1) {
				this.cancel(val.type, val.obj)
			} else {
				this.showConfirm = false
				this.$refs.status.$refs.commonPopup.open(val.type)
				this.textTip = '请联系商家进行取消！'
			}
		},
		// 再来一单
		async oneMoreOrder(id) {
			repetitionOrder(id).then(res => {
				if (res.code === 1) {
					uni.reLaunch({
						url: '/pages/index/index'
					})
				}
			})
		},
		// 处理状态
		statusWord(status) {
			if (this.timeout && status === 1 || this.orderDetailsData.status === 6) {
				return '订单已取消'
			}
			switch (status) {
				case 2:
					return '等待商家处理'
				case 3:
					return '商家已接单'
				case 4:
					return '订单派送中'
				case 5:
					return '订单已完成'
			}
		},
		// 订单倒计时
		runTimeBack(time) {
			const end = Date.parse(time.replace(/-/g, "/"))

			const now = Date.parse(new Date())
			const m15 = 15 * 60 * 1000
			const msec = m15 - (now - end)
			if (msec < 0) {
				this.timeout = true
				clearTimeout(this.times)
				this.cancel('center', this.orderDetailsData) //超时的时候取消订单
			} else {
				let min = parseInt(msec / 1000 / 60 % 60)
				let sec = parseInt(msec / 1000 % 60)
				if (min < 10) {
					min = '0' + min
				} else {
					min = min
				}
				if (sec < 10) {
					sec = '0' + sec
				} else {
					sec = sec
				}
				this.rocallTime = min + ':' + sec
				let that = this
				if (min >= 0 && sec >= 0) {
					if (min === 0 && sec === 0) {
						this.timeout = true
						clearTimeout(this.times)
						this.cancel('center', this.orderDetailsData) //超时的时候取消订单
						return
					}
					this.times = setTimeout(function () {
						that.runTimeBack(time)
					}, 1000)
				}
			}
		},

		// 重新拼装image
		getNewImage(image) {
			return `${baseUrl}/common/download?name=${image}`
		},
		// 返回上一级
		goBack() {
			uni.redirectTo({
				url: '/pages/historyOrder/historyOrder'
			})
		},
		openPopuos(type) {
			this.$refs.status.$refs.commonPopup.open(type)
		},
		// 加载退款申请状态
		loadRefund(orderId) {
			orderRefundStatus(orderId).then(res => {
				if (res.code !== 1) return
				const info = res.data.apply || null
				this.refundInfo = info
				const status = info && info.status
				if (status === 'PENDING' && !this.refundTimer) {
					this.refundTimer = setInterval(() => this.loadRefund(orderId), 5000)
				}
				if (status && status !== 'PENDING') {
					if (this.refundTimer) { clearInterval(this.refundTimer); this.refundTimer = null }
					if (this.lastRefundStatus === 'PENDING' && status === 'APPROVED') {
						uni.showToast({ title: '商家已同意退款', icon: 'none' })
						this.getBaseData(orderId)
					}
					if (this.lastRefundStatus === 'PENDING' && status === 'REJECTED') {
						uni.showToast({ title: '退款申请被驳回', icon: 'none' })
					}
				}
				this.lastRefundStatus = status || null
			}).catch(() => {})
		},
		// 用户申请退款：只创建申请，不直接改订单
		handleRefund(type) {
			if (this.refundInfo && this.refundInfo.status === 'PENDING') {
				uni.showToast({ title: '退款申请审核中', icon: 'none' })
				return
			}
			uni.showModal({
				title: '申请退款',
				editable: true,
				placeholderText: '请填写退款原因（必填）',
				content: '',
				success: (r) => {
					if (!r.confirm) return
					const reason = (r.content || '').trim()
					if (!reason) {
						uni.showToast({ title: '请填写退款原因', icon: 'none' })
						return
					}
					applyOrderRefund({ orderId: this.orderDetailsData.id, reason }).then(res => {
						if (res.code === 1) {
							uni.showToast({ title: '已提交，等待商家审核', icon: 'none' })
							this.loadRefund(this.orderDetailsData.id)
						}
					}).catch(err => {
						uni.showToast({ title: (err.data && err.data.msg) || (err.msg) || '提交失败', icon: 'none' })
					})
				}
			})
		},
		// 拨打电话弹层
		handlePhone(type, phone) {
			// 暂时关闭打电话
			this.$refs.phone.open(type)

			this.phone = phone;
		},
		// 关闭弹层
		closePopup(type) {
			this.$refs.phone.close(type)
		},
		// closePopupInfo
		closePopupInfo(type) {
			this.$refs.status.$refs.commonPopup.close(type)
			this.getBaseData(this.orderId)
		},
		// 立即支付
		handlePay(id) {
			const obj = {
				orderNumber: this.orderDetailsData.number,
				orderAmount: this.orderDetailsData.amount,
				orderTime: this.orderDetailsData.orderTime
			}
			this.setOrderData(obj)
			uni.redirectTo({
				url: '/pages/pay/index?orderId=' + id
			})
		},
		call() {
			call(this.phone)
		},
	}
}