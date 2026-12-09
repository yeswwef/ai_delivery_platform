import Vue from 'vue'
import Vuex from 'vuex'

Vue.use(Vuex)

const store = new Vuex.Store({
	state: {
		storeInfo: {}, // 店铺请求的id信息
		shopInfo: '',  // 店铺详细信息
		orderListData: [],// 购物车列表信息
		lodding: false,
		sessionId: '',
		addressBackUrl: '',
		dishTypeIndex: 0,
		shopPhone: '', //店铺电话
		shopStatus: {}, //店铺状态
		orderData: {},
		// H5 路由跳转会整页刷新，token 必须落本地，否则详情/历史页会 401
		token: uni.getStorageSync('token') || '',
		userId: uni.getStorageSync('userId') || null,
		baseUserInfo: uni.getStorageSync('userInfo') || {},
		arrivals: '',
		remarkData: '',//备注
		addressData: {}, //地址选择
		deliveryFee: 0,// 配送费
		gender: 0 // 收货地址对应的 性别  0 先生  1 女士
	},
	mutations: {
		setStoreInfo(state, provider) {
			state.storeInfo = provider
		},
		setShopInfo(state, provider) {
			state.shopInfo = provider
		},
		initdishListMut(state, provider) {
			state.orderListData = provider
		},
		setBaseUserInfo(state, provider) {
			state.baseUserInfo = provider
			uni.setStorageSync('userInfo', provider || {})
		},
		setUserId(state, provider) {
			state.userId = provider
			uni.setStorageSync('userId', provider)
		},
		setLodding(state, provider) {
			state.lodding = provider
		},
		setSessionId(state, provider) {
			state.sessionId = provider
		},
		setAddressBackUrl(state, provider) {
			state.addressBackUrl = provider
		},
		setDishTypeIndex(state, provider) {
			state.dishTypeIndex = provider
		},
		setShopPhone(state, provider) {
			state.shopPhone = provider
		},
		setShopStatus(state, provider) {
			state.shopStatus = provider
		},
		setOrderData(state, provider) {
			state.orderData = provider

		},
		setToken(state, provider) {
			state.token = provider
			uni.setStorageSync('token', provider)
			if (!provider) {
				state.userId = null
				state.baseUserInfo = {}
				uni.removeStorageSync('userId')
				uni.removeStorageSync('userInfo')
			}
		},
		setArrivalTime(state, provider) {
			state.arrivals = provider
		},
		// 保存备注
		setRemark(state, provider) {
			state.remarkData = provider
		},
		// 保存地址
		setAddress(state, provider) {
			state.addressData = provider
		},
		// 保存配送费
		setDeliveryFee(state, deliveryFee) {
			state.deliveryFee = deliveryFee
		},
		// 设置性别
		setGender(state, gender) {
			state.gender = gender
		}
	},
	actions: {

	}
})

export default store
