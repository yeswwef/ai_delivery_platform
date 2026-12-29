import { request } from "../../utils/request.js"

// 开桌
export const openTable = (params) =>
	request({
		url: `/user/table/open/${params.tableId}/${params.seatNumber}`,
		method: 'GET',
		params
	})

// 获取桌台状态
export const getTableState = (params) =>
	request({
		url: `/user/table/tableStatus/${params.shopId}/${params.storeId}/${params.tableId}`,
		method: 'GET',
		params,
	})

// 获取购物车菜品
export const getTableOrderDishList = (params) =>
	request({
		url: `/user/order/shopCart//${params.tableId}`,
		method: 'GET',
		params
	})
// 获取菜品规格
export const getMoreNorm = (params) =>
	request({
		url: `/user/dish/flavor/${params.dishId}`,
		method: 'GET',
		params,
	})

// 获取菜品分类列表	
export const getList = (params) =>
	request({
		url: `/user/dish/category`,
		method: 'GET',
		params,
	})

// 获取菜品详情	
export const getDishDetail = (params) =>
	request({
		url: `/user/dish/setmealDishList/${params.setmealId}`,
		method: 'GET',
		params,
	})

// 根据分类获取菜品列表
export const getDishList = (params) =>
	request({
		url: `/user/dish/dishPageList/${params.categoryId}/${params.type}/${params.page}/${params.pageSize}`,
		method: 'GET',
		params
	})

// 加菜
export const addDish = (params) =>
	request({
		url: `/user/order/addDish`,
		method: 'POST',
		params
	})

// 减菜
export const delDish = (params) =>
	request({
		url: `/user/order/decreaseDish/${params.tableId}/${params.dishId}`,
		method: 'GET',
		params
	})

// 清空购物车
export const clearOrder = (params) =>
	request({
		url: `/user/order/cleanShopCart/${params.tableId}`,
		method: 'GET',
		params
	})

// 提交订单 
export const payOrder = (params) =>
	request({
		url: `/user/order/pay/${params.tableId}/${params.jsCode}`,
		method: 'GET',
		params
	})


// 用户登录
export const userLogin = (params) => {
	return request({
		url: '/user/user/login',
		method: 'POST',
		params
	})
}

// 菜品和套餐的分类
export const getCategoryList = (params) => {
	return request({
		url: '/user/category/list',
		method: 'GET',
		params
	})
}

// 查询菜品管理列表
export const dishListByCategoryId = (params) => {
	return request({
		url: '/user/dish/list',
		method: 'GET',
		params
	})
}

// 文件下载---预览
export const commonDownload = (params) => {
	return request({
		url: '/user/common/download',
		method: 'GET',
		params
	})
}


// 购物车----加菜功能实现
export const addShoppingCart = (params) => {
	return request({
		url: '/user/shoppingCart',
		method: 'POST',
		params
	})
}

// 根据type类型查询是套餐的接口
export const querySetmeaList = (params) => {
	return request({
		url: '/user/setmeal/list',
		method: 'GET',
		params
	})
}

// 获取购物车集合
export const getShoppingCartList = (params = {}) => {
	const storeId = params.storeId || Number(uni.getStorageSync('currentStoreId') || 1)
	return request({
		url: '/user/shoppingCart/list',
		method: 'GET',
		params: { ...params, storeId }
	})
}


// 修改购物车数量功能
export const editHoppingCart = (params) => {
	return request({
		url: '/user/shoppingCart',
		method: 'PUT',
		params
	})
}


// 购物车新增接口-new
export const newAddShoppingCartAdd = (params) => {
	return request({
		url: '/user/shoppingCart/add',
		method: 'POST',
		params
	})
}


// 购物车减菜接口-new 
export const newShoppingCartSub = (params) => {
	return request({
		url: '/user/shoppingCart/sub',
		method: 'POST',
		params
	})
}


// 清除购物车
export const delShoppingCart = (params) => {
	return request({
		url: '/user/shoppingCart/clean',
		method: 'DELETE',
		params
	})
}


// 最近订单和历史订单
export const queryOrderUserPage = (params) => {
	return request({
		url: '/user/order/userPage',
		method: 'GET',
		params
	})
}


// 用户下单
export const submitOrderSubmit = (params, idempotencyKey) => {
	const headers = {}
	if (idempotencyKey) {
		headers['Idempotency-Key'] = idempotencyKey
	}
	return request({
		url: '/user/order/submit',
		method: 'POST',
		params,
		headers
	})
}


// 查询地址列表
export const queryAddressBookList = (params) => {
	return request({
		url: '/user/addressBook/list',
		method: 'GET',
		params
	})
}

// 新增默认接口
export const putAddressBookDefault = (params) => {
	return request({
		url: '/user/addressBook/default',
		method: 'PUT',
		params
	})
}


// 新增地址接口
export const addAddressBook = (params) => {
	return request({
		url: '/user/addressBook',
		method: 'POST',
		params
	})
}

// 修改地址接口
export const editAddressBook = (params) => {
	return request({
		url: '/user/addressBook',
		method: 'PUT',
		params
	})
}

// 删除地址
export const delAddressBook = (id) => {
	return request({
		url: `/user/addressBook/?id=${id}`,
		method: 'DELETE',
		params: { id }
	})
}

// 查询地址通过id
export const queryAddressBookById = (params) => {
	return request({
		url: `/user/addressBook/${params.id}`,
		method: 'GET',
		params
	})
}


// 再来一单
export const oneOrderAgain = (params) => {
	return request({
		url: '/user/order/again',
		method: 'POST',
		params
	})
}

// 查询默认地址
export const getAddressBookDefault = () => {
	return request({
		url: '/user/addressBook/default',
		method: 'GET'
	})
}


// 此接口为首页查询套餐详情展示的接口
export const querySetmealDishById = (params) => {
	return request({
		url: `/user/setmeal/dish/${params.id}`,
		method: 'GET'
	})
}
// v2.0添加接口
// 获取首页店铺信息
export const getShopStatus = (params) => {
	return request({
		url: `/user/shop/status`,
		method: 'GET',
		params
	})
}
// 获取门店详情
export const getStoreDetail = (id) => {
	return request({
		url: `/user/store/${id}`,
		method: 'GET'
	})
}
// 获取店铺信息
export const getMerchantInfo = (params) => {
	return request({
		url: `/user/shop/getMerchantInfo`,
		method: 'GET'
	})
}
// 历史订单
export const getOrderPage = (params) => {
	return request({
		url: '/user/order/historyOrders',
		method: 'GET',
		params
	})
}
// 订单详情
export const getOrderDetail = (params) =>
	request({
		url: `/user/order/orderDetail/${params}`,
		method: 'GET'
	})
// 订单配送进度（骑手端）
export const getOrderDelivery = (params) =>
	request({
		url: `/user/order/${params}/delivery`,
		method: 'GET'
	})
// 取消订单
export const cancelOrder = (params) =>
	request({
		url: `/user/order/cancel/${params}`,
		method: 'PUT'
	})
// 催单
export const reminderOrder = (params) =>
	request({
		url: `/user/order/reminder/${params}`,
		method: 'GET'
	})
// 订单支付
export const paymentOrder = (params) =>
	request({
		url: `/user/order/payment`,
		method: 'PUT',
		params
	})
// 再来一单
export const repetitionOrder = (params) =>
	request({
		url: `/user/order/repetition/${params}`,
		method: 'POST'
	})


// 获取用户送餐期望时间
export const getEstimatedDeliveryTime = (params) =>
	request({
		url: `/user/order/getEstimatedDeliveryTime`,
		method: 'get',
		params
	})
// 查询用户订单支付状态列表信息
export const queryOrdersCheckStatus = (params) =>
	request({
		url: `/user/order/queryOrdersCheckStatus`,
		method: 'get',
		params
	})



// ===== P2 �Ź� =====
export const groupSetmealPage = (params) =>
	request({ url: '/user/group/setmeal/page', method: 'GET', params })

export const groupSetmealDetail = (id) =>
	request({ url: `/user/group/setmeal/${id}`, method: 'GET' })

export const createGroupOrder = (data) =>
	request({ url: '/user/group/order', method: 'POST', params: data })

export const payGroupOrder = (orderNumber) =>
	request({ url: '/user/group/order/pay', method: 'POST', params: { orderNumber } })

export const myVouchers = (status) =>
	request({ url: '/user/group/voucher/list', method: 'GET', params: status ? { status } : {} })

export const getGroupOrderCount = () =>
	request({ url: '/user/group/order/count', method: 'GET' })

export const groupVoucherByOrder = (orderId) =>
	request({ url: `/user/group/voucher/order/${orderId}`, method: 'GET' })


// ===== 账号登录 =====
export const userPasswordLogin = (data) =>
	request({ url: '/user/user/login/password', method: 'POST', params: data })

export const userRegister = (data) =>
	request({ url: '/user/user/register', method: 'POST', params: data })

export const userGetProfile = () =>
	request({ url: '/user/user/profile', method: 'GET' })

export const userUpdateProfile = (data) =>
	request({ url: '/user/user/profile', method: 'PUT', params: data })

export const userChangePassword = (data) =>
	request({ url: '/user/user/password', method: 'PUT', params: data })

// ===== 用户中心：浏览 / 会员 / 优惠券 =====
export const recordBrowse = (data) =>
	request({ url: '/user/browse', method: 'POST', params: data })

export const getBrowseHistory = () =>
	request({ url: '/user/browse', method: 'GET' })

export const getMembershipPlans = () =>
	request({ url: '/user/membership/plans', method: 'GET' })

export const getMyMembership = () =>
	request({ url: '/user/membership/mine', method: 'GET' })

export const buyMembership = (level) =>
	request({ url: '/user/membership/buy', method: 'POST', params: { level } })

const currentStoreId = () => Number(uni.getStorageSync('currentStoreId') || 1)

export const getCouponTemplates = (storeId) =>
	request({ url: '/user/coupon/templates', method: 'GET', params: { storeId: storeId || currentStoreId() } })

export const grabCoupon = (id, storeId) =>
	request({ url: `/user/coupon/grab/${id}`, method: 'POST', params: { storeId: storeId || currentStoreId() } })

export const getStoreList = () =>
	request({ url: '/user/store/list', method: 'GET' })

export const getMyCoupons = () =>
	request({ url: '/user/coupon/mine', method: 'GET', params: { storeId: currentStoreId() } })

export const getAvailableCoupons = (amount) =>
	request({ url: '/user/coupon/available', method: 'GET', params: { storeId: currentStoreId(), amount: amount } })

// ===== P3 AI =====
const aiStoreId = () => Number(uni.getStorageSync('currentStoreId') || 1)

export const aiChat = (data) =>
	request({ url: '/user/ai/chat', method: 'POST', params: { ...data, storeId: aiStoreId() } })

export const aiCartAdd = (data) =>
	request({ url: '/user/ai/cart/add', method: 'POST', params: { ...data, storeId: data.storeId || aiStoreId() } })

export const aiStoreSwitch = (data) =>
	request({ url: '/user/ai/store/switch', method: 'POST', params: data })


// ===== P4 Agent 任务 =====
export const agentRuns = () =>
	request({ url: '/user/agent/runs', method: 'GET' })

export const agentCreate = (message) =>
	request({ url: '/user/agent/runs', method: 'POST', params: { message } })

export const agentDetail = (id) =>
	request({ url: '/user/agent/runs/' + id, method: 'GET' })

export const agentSelect = (id, orderId) =>
	request({ url: '/user/agent/runs/' + id + '/select', method: 'POST', params: { orderId } })

export const agentApprove = (id, data) =>
	request({ url: '/user/agent/runs/' + id + '/approve', method: 'POST', params: data || {} })

export const agentCancel = (id, comment) =>
	request({ url: '/user/agent/runs/' + id + '/cancel', method: 'POST', params: { comment } })

export const agentSchedules = () =>
	request({ url: '/user/agent/schedules', method: 'GET' })

export const agentScheduleCreate = (message, time) =>
	request({ url: '/user/agent/schedules', method: 'POST', params: { message, time } })

export const agentScheduleCancel = (id) =>
	request({ url: '/user/agent/schedules/' + id, method: 'DELETE' })

export const agentCollab = (message) =>
	request({ url: '/user/agent/collab', method: 'POST', data: { message } })

export const agentCollabList = () =>
	request({ url: '/user/agent/collab', method: 'GET' })


export const aiOrderSubmit = (remark) =>
	request({ url: '/user/ai/order/submit', method: 'POST', params: { remark } })


export const aiFeedback = (data) =>
	request({ url: '/user/ai/feedback', method: 'POST', params: data })

export const aiConversations = () =>
	request({ url: '/user/ai/conversations', method: 'GET', params: { storeId: aiStoreId() } })

export const aiHistory = (conversationId) =>
	request({ url: '/user/ai/history/' + conversationId, method: 'GET', params: { storeId: aiStoreId() } })

export const aiHandoffRequest = (data) =>
	request({ url: '/user/ai/handoff/request', method: 'POST', params: { ...data, storeId: aiStoreId() } })

export const aiHandoffStatus = (conversationId) =>
	request({ url: '/user/ai/handoff/status', method: 'GET', params: { conversationId, storeId: aiStoreId() } })

export const aiHandoffCancel = (data) =>
	request({ url: '/user/ai/handoff/cancel', method: 'POST', params: data })

export const aiHandoffMessage = (data) =>
	request({ url: '/user/ai/handoff/message', method: 'POST', params: data })

export const aiHandoffMessages = (conversationId, afterId = 0) =>
	request({ url: '/user/ai/handoff/messages', method: 'GET', params: { conversationId, afterId } })

export const aiHandoffRate = (data) =>
	request({ url: '/user/ai/handoff/rate', method: 'POST', params: data })

export const userCaptcha = () =>
	request({ url: '/user/user/captcha', method: 'GET' })
// 用户退款申请与状态
export const applyOrderRefund = (params) =>
	request({ url: '/user/order/refund/apply', method: 'POST', params })

export const orderRefundStatus = (orderId) =>
	request({ url: '/user/order/refund/status/' + orderId, method: 'GET' })