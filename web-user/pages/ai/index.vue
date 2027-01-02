<template>
	<view class="ai-page">
		<view class="ai-head" :style="{ paddingTop: statusBarHeight + 'px' }">
			<view class="head-row">
				<view class="back" @click="goBack">‹</view>
				<view class="head-title">
					<view class="title">真香客服</view>
					<view class="sub">点餐 · 查订单 · 售后</view>
				</view>
				<view class="head-spark" @click="openHistory">
					<image class="record-ico" src="/static/home/3d/notebook.png" mode="aspectFit" />
					<text class="record-text">记录</text>
				</view>
			</view>
		</view>

		<view v-if="historyOpen" class="history-mask" @click="historyOpen = false">
			<view class="history-panel" @click.stop>
				<view class="hp-head">
					<text class="hp-title">对话记录</text>
					<text class="hp-new" @click="newChat">新对话</text>
				</view>
				<scroll-view class="hp-list" scroll-y>
					<view v-for="c in conversations" :key="c.id" class="hp-item" @click="pickConversation(c)">
						<view class="hp-item-title">{{ c.title || '新会话' }}</view>
						<view class="hp-item-sub">{{ c.lastMessage || '暂无消息' }}</view>
						<view class="hp-item-meta">{{ c.messageCount || 0 }} 条</view>
					</view>
					<view v-if="!conversations.length" class="hp-empty">还没有对话，去问一句吧</view>
				</scroll-view>
			</view>
		</view>

		<view v-if="handoff && handoff.status !== 'CLOSED'" class="handoff-banner">
			<view class="hb-main">
				<view class="hb-title">{{ handoff.status === 'ACTIVE' ? (handoff.agentName ? '人工客服 · ' + handoff.agentName : '人工客服已接入') : '已转接人工客服' }}</view>
				<view class="hb-sub">{{ handoffStatusText }}</view>
			</view>
			<view v-if="handoff.status === 'WAITING'" class="hb-cancel" @click="cancelHandoff">取消转接</view>
		</view>

		<view v-if="pendingRating && !isHandoff" class="rate-card">
			<view class="rate-main">
				<view class="rate-title">本次人工服务已结束</view>
				<view class="rate-sub">请评价 {{ pendingRating.agentName || '人工客服' }} 的服务{{ pendingRating.closedAt ? ' · ' + pendingRating.closedAt : '' }}</view>
			</view>
			<view class="rate-btns">
				<button class="rate-btn good" :disabled="ratingSending" @click="submitHandoffRating('SATISFIED')">满意</button>
				<button class="rate-btn bad" :disabled="ratingSending" @click="submitHandoffRating('UNSATISFIED')">不满意</button>
			</view>
			<textarea v-model="ratingComment" class="rate-input" maxlength="200" placeholder="补充一句评价（选填）" />
		</view>

		<scroll-view class="chat-scroll" scroll-y :scroll-into-view="scrollTo" :scroll-with-animation="true">
			<view class="chat-inner">
				<view v-for="(m, i) in messages" :key="m.id || i" :id="'msg-' + i" class="msg" :class="m.role">
					<view v-if="m.role === 'assistant'" class="avatar ai-avatar">
						<image class="avatar-img" src="/static/home/ai-cat.svg" mode="aspectFit" />
					</view>
					<view v-if="m.role === 'agent'" class="avatar agent-avatar">
						<text class="agent-letter">客</text>
					</view>
					<view v-if="m.role === 'user'" class="avatar user-avatar">
						<image v-if="userAvatar" class="avatar-img" :src="userAvatar" mode="aspectFill" />
						<text v-else class="avatar-letter">{{ userInitial }}</text>
					</view>
					<view class="bubble-wrap">
						<view class="bubble">
							<text class="answer">{{ m.content || (m.streaming ? '正在思考…' : '') }}</text>
							<text v-if="m.streaming" class="cursor">▍</text>
						</view>
						<view v-if="!m.streaming && m.content" class="copy-line" @click.stop="copyText(m.content)">复制</view>
						<view v-if="!m.streaming && m.role === 'assistant' && m.runId && !m.feedbackDone" class="fb-line">
							<text class="fb-tip">这条回答有用吗？</text>
							<text class="fb-btn" @click.stop="sendFeedback(m, 'UP')">有用</text>
							<text class="fb-btn" @click.stop="sendFeedback(m, 'DOWN')">没用</text>
						</view>

						<view v-if="m.storeSwitch" class="store-switch-card">
							<view class="ss-title">切换门店</view>
							<view class="ss-desc">从「{{ m.storeSwitch.oldStoreName || m.storeSwitch.fromStoreName || '当前门店' }}」切换到「{{ m.storeSwitch.storeName }}」</view>
							<view class="ss-warn">切换会清空当前门店购物车（{{ m.storeSwitch.cartCount || 0 }} 件），且不可恢复</view>
							<view class="ss-btns">
								<button class="ss-ghost" @click="m.storeSwitch = null">先不切</button>
								<button class="ss-main" @click="confirmStoreSwitch(m)">确认切换</button>
							</view>
						</view>

						<view v-if="m.sources && m.sources.length" class="sources">
							<text class="source-label">参考</text>
							<text v-for="s in m.sources" :key="s.title" class="source">{{ s.title }}</text>
						</view>

						<view v-if="m.products && m.products.length" class="products">
							<view v-for="p in m.products" :key="p.type + p.id" class="product" @click="quickAsk('来一份' + p.name)">
								<image class="p-img" :src="p.image || '/static/logo_ruiji.png'" mode="aspectFill" />
								<view class="p-info">
									<view class="p-name">{{ p.name }}</view>
									<view class="p-desc">{{ p.description || '真香推荐' }}</view>
									<view class="p-bottom">
										<text class="p-price">¥{{ p.price }}</text>
										<text v-if="p.quantity > 1" class="p-qty">×{{ p.quantity }}</text>
										<text v-if="m.intent !== 'combo'" class="p-add">加入</text>
									</view>
								</view>
							</view>
						</view>

						<view v-if="m.intent === 'combo' && comboItems(m).length && !m.comboAdded" class="confirm">
							<view class="confirm-title">确认把以下 {{ comboItems(m).length }} 件加入购物车？</view>
							<view v-for="(p, pi) in comboItems(m)" :key="pi" class="confirm-row" style="margin-bottom:8rpx">
								<image class="c-img" :src="p.image || '/static/logo_ruiji.png'" mode="aspectFill" />
								<view class="c-info">
									<view class="c-name">{{ p.name }}</view>
									<view class="c-sub">¥{{ p.price }} × {{ p.quantity || 1 }}</view>
								</view>
							</view>
							<button class="combo-btn" :loading="adding" @click="addCombo(m)">全部加入购物车 · ¥{{ comboTotal(m) }}</button>
							<view class="confirm-link"><text class="cart-link" @click="goCart">去购物车 →</text></view>
						</view>

						<view v-if="m.confirm && m.intent !== 'combo'" class="confirm">
							<view class="confirm-title">确认加入购物车？</view>
							<view class="confirm-row">
								<image class="c-img" :src="m.confirm.image || '/static/logo_ruiji.png'" mode="aspectFill" />
								<view class="c-info">
									<view class="c-name">{{ m.confirm.name }}</view>
									<view class="c-sub">¥{{ m.confirm.price }} × {{ m.confirm.quantity }}</view>
								</view>
							</view>
							<view class="confirm-btns">
								<button class="c-ghost" @click="m.confirm = null">再想想</button>
								<button class="c-main" :loading="adding" @click="addCart(m.confirm)">确认加入</button>
							</view>
							<view class="confirm-link"><text class="cart-link" @click="goCart">去购物车 →</text></view>
						</view>

						<view v-if="m.orderConfirm" class="order-confirm">
							<view v-if="m.orderConfirm.empty" class="oc-empty">
								<view class="oc-title">购物车是空的</view>
								<view class="oc-sub">先去点餐，再回来下单</view>
								<button class="oc-main" @click="goMenu">去点餐</button>
							</view>
							<view v-else-if="m.orderConfirm.error" class="oc-empty">
								<view class="oc-title">还不能下单</view>
								<view class="oc-sub">{{ m.orderConfirm.error }}</view>
								<button class="oc-main" @click="goAddress">去添加地址</button>
							</view>
							<view v-else>
								<view class="oc-title">确认下单</view>
								<view v-for="(it, idx) in m.orderConfirm.items" :key="idx" class="oc-item">
									<text class="oc-name">{{ it.name }} ×{{ it.number }}</text>
									<text class="oc-price">¥{{ it.amount }}</text>
								</view>
								<view class="oc-line">打包费 ¥{{ m.orderConfirm.packAmount }} · 配送费 ¥{{ m.orderConfirm.deliveryFee }}</view>
								<view class="oc-total">合计 ¥{{ m.orderConfirm.total }}</view>
								<view class="oc-addr">送到：{{ m.orderConfirm.addressLine }}</view>
								<button class="oc-main" :loading="ordering" @click="confirmOrder(m)">确认下单</button>
								<text class="oc-link" @click="goCart">去改购物车 →</text>
							</view>
						</view>

						<view v-if="m.cart && m.cart.count && m.showCart" class="cart-tip">
							购物车已有 {{ m.cart.count }} 件，合计 ¥{{ m.cart.total }}
							<text class="cart-link" @click="goCart">去结算 →</text>
						</view>

						<view v-if="m.quick" class="quick-list">
							<view v-for="q in quickQuestions" :key="q" class="quick" @click="quickAsk(q)">{{ q }}</view>
						</view>
					</view>
				</view>

				<view id="chat-end" class="chat-end"></view>
			</view>
		</scroll-view>

		<view class="composer">
			<input
				v-model="input"
				class="input"
				:disabled="isHandoffWaiting"
				:placeholder="isHandoffWaiting ? '正在等待人工客服接入…' : (isHandoffActive ? '回复人工客服…' : '想吃点什么？比如：3人100元不吃辣')"
				confirm-type="send"
				@confirm="send()"
			/>
			<view class="send" :class="{ disabled: !input || loading || isHandoffWaiting }" @click="send()">↑</view>
		</view>
	</view>
</template>

<script>
	import store from '../../store'
		import { aiChat, aiCartAdd, aiOrderSubmit, aiFeedback, getShoppingCartList, aiHistory, aiConversations, aiStoreSwitch, aiHandoffStatus, aiHandoffCancel, aiHandoffMessage, aiHandoffMessages, aiHandoffRate } from '../api/api'
	import { baseUrl, fileBaseUrl } from '../../utils/env'

	export default {
		data() {
			return {
				statusBarHeight: 0,
				input: '',
				loading: false,
				adding: false,
				ordering: false,
				conversationId: null,
				handoff: null,
				handoffTimer: null,
				lastHandoffMessageId: 0,
				cancellingHandoff: false,
				pendingRating: null,
				ratingSending: false,
				ratingComment: '',
				handoffWs: null,
				handoffWsConnected: false,
				handoffWsRetry: null,
				historyOpen: false,
				conversations: [],
				scrollTo: '',
				quickQuestions: ['3人100元不吃辣', '推荐招牌菜', '我的订单到哪了', '购物车里有什么', '你是什么模型', '转人工'],
				messages: [
					{
						role: 'assistant',
						content: '晚上好呀，我是真香客服。告诉我人数、预算和口味，我帮你配一桌；也可以查订单、问配送和售后。',
						quick: true
					}
				]
			}
		},
		computed: {
			userInfo() {
				return this.$store.state.baseUserInfo || {}
			},
			userAvatar() {
				const a = this.userInfo.avatar || ''
				return a ? (/^https?:\/\//.test(a) ? a : (fileBaseUrl + a)) : ''
			},
			userInitial() {
				const n = this.userInfo.name || this.userInfo.username || '我'
				return String(n).charAt(0).toUpperCase()
			},
			isHandoff() {
				return !!(this.handoff && (this.handoff.status === 'WAITING' || this.handoff.status === 'ACTIVE'))
			},
			isHandoffWaiting() {
				return !!(this.handoff && this.handoff.status === 'WAITING')
			},
			isHandoffActive() {
				return !!(this.handoff && this.handoff.status === 'ACTIVE')
			},
			handoffStatusText() {
				const h = this.handoff || {}
				if (h.status === 'ACTIVE') return '人工客服正在当前会话为你服务，直接发消息即可'
				if (h.status === 'WAITING') {
					const pos = Number(h.queuePosition || 0)
					const ahead = Number(h.waitingAhead || 0)
					const online = Number(h.onlineAgents || 0)
					let text = online === 0 ? '当前暂无客服在线，已为你排队' : (h.allBusy ? '客服当前全忙，已为你排队' : '正在等待客服接入')
					if (pos > 0) text += `（第 ${pos} 位${ahead > 0 ? '，前面还有 ' + ahead + ' 位' : ''}）`
					if (h.estimatedWaitMinutes) text += `，预计等待约 ${h.estimatedWaitMinutes} 分钟`
					return text + '，请稍候…'
				}
				return ''
			}
		},
		onUnload() {
			this.stopHandoffPolling()
			this.closeHandoffSocket()
		},
		onLoad(options) {
			// #ifdef H5
			this.statusBarHeight = 0
			if (!store.state.token) {
				uni.reLaunch({ url: '/pages/login/index' })
				return
			}
			// #endif
			// #ifndef H5
			this.statusBarHeight = uni.getSystemInfoSync().statusBarHeight || 20
			// #endif
			const passed = options && options.conversationId ? Number(options.conversationId) : 0
			const stored = Number(uni.getStorageSync('lastConversationId') || 0)
			const cid = passed || stored
			if (cid) {
				this.conversationId = cid
				this.loadHistory(cid)
			}
			this.$nextTick(() => this.scrollBottom())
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
			goAgent() {
				uni.navigateTo({ url: '/pages/agent/index' })
			},
			async openHistory() {
				this.historyOpen = true
				try {
					const res = await aiConversations()
					this.conversations = (res && res.data) || []
				} catch (e) {
					this.conversations = []
				}
			},
			pickConversation(c) {
				this.historyOpen = false
				this.conversationId = c.id
				this.loadHistory(c.id)
			},
			newChat() {
				this.historyOpen = false
				this.conversationId = null
				this.handoff = null
				this.pendingRating = null
				this.lastHandoffMessageId = 0
				this.stopHandoffPolling()
				this.closeHandoffSocket()
				uni.removeStorageSync('lastConversationId')
				this.messages = [{
					role: 'assistant',
					content: '晚上好呀，我是真香客服。告诉我人数、预算和口味，我帮你配一桌；也可以查订单、问配送和售后。',
					quick: true
				}]
			},
			async syncCart() {
				const res = await getShoppingCartList()
				const list = (res && res.data) || []
				this.$store.commit('initdishListMut', list)
				return list
			},
			async goCart() {
				try {
					await this.syncCart()
					uni.navigateTo({ url: '/pages/order/index' })
				} catch (err) {
					uni.showToast({ title: (err && err.msg) || '购物车同步失败', icon: 'none' })
				}
			},
			goMenu() {
				uni.navigateTo({ url: '/pages/index/index' })
			},
			goAddress() {
				uni.navigateTo({ url: '/pages/address/address' })
			},
			async sendFeedback(m, rating) {
				try {
					await aiFeedback({
						runId: m.runId,
						conversationId: this.conversationId,
						rating,
						comment: ''
					})
					this.$set(m, 'feedbackDone', true)
					uni.showToast({ title: rating === 'UP' ? '感谢反馈' : '已记录，我们会改进', icon: 'none' })
				} catch (e) {
					uni.showToast({ title: '反馈失败，稍后再试', icon: 'none' })
				}
			},
			copyText(text) {
				const value = text || ''
				if (!value) return
				const done = () => uni.showToast({ title: '已复制', icon: 'none' })
				if (typeof navigator !== 'undefined' && navigator.clipboard && navigator.clipboard.writeText) {
					navigator.clipboard.writeText(value).then(done).catch(() => {
						uni.setClipboardData({ data: value, success: done })
					})
					return
				}
				uni.setClipboardData({ data: value, success: done })
			},
			async confirmOrder(m) {
				if (this.ordering) return
				this.ordering = true
				try {
					const res = await aiOrderSubmit('AI 助手下单')
					if (res && res.code === 1) {
						const orderId = res.data && res.data.orderId
						uni.showToast({ title: '下单成功', icon: 'success' })
						setTimeout(() => {
							uni.navigateTo({ url: '/pages/pay/index?orderId=' + orderId })
						}, 600)
					} else {
						uni.showToast({ title: (res && res.msg) || '下单失败', icon: 'none' })
					}
				} catch (err) {
					uni.showToast({ title: (err && err.msg) || '下单失败', icon: 'none' })
				} finally {
					this.ordering = false
				}
			},
			scrollBottom() {
				this.scrollTo = 'chat-end'
				this.$nextTick(() => {
					this.scrollTo = ''
					this.$nextTick(() => {
						this.scrollTo = 'chat-end'
					})
				})
			},
			quickAsk(text) {
				this.input = text
				this.send()
			},
			send() {
				const text = (this.input || '').trim()
				if (this.isHandoffWaiting) {
					uni.showToast({ title: '正在等待人工客服接入', icon: 'none' })
					return
				}
				if (!text || this.loading) return
				if (this.isHandoffActive) {
					this.sendHandoffMessage(text)
					return
				}
				this.input = ''
				this.messages.push({ role: 'user', content: text })
				const msg = {
					role: 'assistant',
					content: '',
					streaming: true,
					sources: [],
					products: [],
					confirm: null,
					storeSwitch: null,
					cart: null,
					intent: '',
					showCart: false
				}
				this.messages.push(msg)
				this.loading = true
				this.scrollBottom()
				// #ifdef H5
				this._deltaQueue = ''
				this._deltaMsg = msg
				this.streamChat(text, msg)
					.then(() => {
						if (!msg.content || !msg.content.trim()) {
							return this.syncChat(text, msg)
						}
					})
					.catch(() => this.syncChat(text, msg))
					.finally(() => {
						msg.streaming = false
						this.loading = false
						this.scrollBottom()
					})
				// #endif
				// #ifndef H5
				this.syncChat(text, msg).finally(() => {
					msg.streaming = false
					this.loading = false
					this.scrollBottom()
				})
				// #endif
			},
			async refreshHandoffStatus(conversationId) {
				if (!conversationId) {
					this.handoff = null
					this.pendingRating = null
					this.stopHandoffPolling()
					this.closeHandoffSocket()
					return
				}
				const prev = this.handoff
				try {
					const res = await aiHandoffStatus(conversationId)
					const data = (res && res.data) || {}
					const h = data.handoff || null
					const valid = h && (h.status === 'WAITING' || h.status === 'ACTIVE')
					this.handoff = valid ? h : null
					this.pendingRating = valid ? null : (data.pendingRating || null)
					if (this.handoff) {
						this.ensureHandoffSocket()
						if (!this.handoffWsConnected) this.startHandoffPolling()
						if (this.handoff.status === 'ACTIVE') {
							await this.fetchHandoffMessages()
						}
					} else {
						this.stopHandoffPolling()
						this.closeHandoffSocket()
						if (prev && prev.status === 'ACTIVE') {
							this.lastHandoffMessageId = 0
							await this.loadHistory(conversationId)
						}
					}
				} catch (e) {
					// 状态查询失败不阻塞聊天
				}
			},
			startHandoffPolling() {
				if (this.handoffTimer) return
				this.handoffTimer = setInterval(() => {
					if (this.conversationId) this.refreshHandoffStatus(this.conversationId)
				}, 3000)
			},
			stopHandoffPolling() {
				if (this.handoffTimer) {
					clearInterval(this.handoffTimer)
					this.handoffTimer = null
				}
			},
			ensureHandoffSocket() {
				// #ifndef H5
				return
				// #endif
				if (typeof WebSocket === 'undefined' || typeof window === 'undefined') return
				if (!this.conversationId) return
				const token = store.state.token || ''
				const userId = store.state.userId || (this.userInfo && (this.userInfo.id || this.userInfo.userId))
				if (!token || !userId) return
				if (this.handoffWs && (this.handoffWs.readyState === 0 || this.handoffWs.readyState === 1)) return
				const proto = window.location.protocol === 'https:' ? 'wss' : 'ws'
				const url = proto + '://' + window.location.host + '/ws/handoff/user/' + userId + '?token=' + encodeURIComponent(token)
				let sock = null
				try { sock = new WebSocket(url) } catch (e) { return }
				this.handoffWs = sock
				sock.onopen = () => {
					if (this.handoffWs !== sock) return
					this.handoffWsConnected = true
					this.stopHandoffPolling()
				}
				sock.onmessage = (ev) => {
					if (this.handoffWs !== sock) return
					this.handleHandoffSocket(ev && ev.data)
				}
				sock.onclose = () => {
					if (this.handoffWs !== sock) return
					this.handoffWs = null
					this.handoffWsConnected = false
					if (this.conversationId && (this.isHandoffWaiting || this.isHandoffActive)) {
						this.startHandoffPolling()
						if (this.handoffWsRetry) clearTimeout(this.handoffWsRetry)
						this.handoffWsRetry = setTimeout(() => { this.ensureHandoffSocket() }, 2000)
					}
				}
				sock.onerror = () => {}
			},
			closeHandoffSocket() {
				if (this.handoffWsRetry) { clearTimeout(this.handoffWsRetry); this.handoffWsRetry = null }
				const sock = this.handoffWs
				this.handoffWs = null
				this.handoffWsConnected = false
				if (sock) { try { sock.onclose = null; sock.close() } catch (e) {} }
			},
			async handleHandoffSocket(raw) {
				let data = null
				try { data = typeof raw === 'string' ? JSON.parse(raw) : raw } catch (e) { return }
				if (!data || !data.type) return
				if (data.type === 'HANDOFF_MESSAGE') {
					const m = this.mapMessage(data.message || {})
					if (!m.id || !m.content) return
					if (this.messages.some((x) => x.id === m.id)) return
					this.messages.push(m)
					this.lastHandoffMessageId = Math.max(this.lastHandoffMessageId || 0, m.id)
					this.$nextTick(() => this.scrollBottom())
				} else if (data.type === 'HANDOFF_UPDATE') {
					if (data.handoff) {
						this.handoff = Object.assign({}, this.handoff || {}, data.handoff)
						if (this.handoff.status === 'ACTIVE') await this.fetchHandoffMessages()
					}
				} else if (data.type === 'HANDOFF_CLOSED') {
					this.handoff = null
					this.stopHandoffPolling()
					this.closeHandoffSocket()
					this.lastHandoffMessageId = 0
					if (this.conversationId) await this.loadHistory(this.conversationId)
				} else if (data.type === 'HANDOFF_REMINDER') {
					uni.showToast({ title: data.message || '人工客服正在等待回复', icon: 'none', duration: 3500 })
				}
			},
			async submitHandoffRating(rating) {
				if (!this.pendingRating || this.ratingSending) return
				const ticketId = this.pendingRating.ticketId
				if (!ticketId) return
				this.ratingSending = true
				try {
					const comment = (this.ratingComment || '').trim().slice(0, 200)
					await aiHandoffRate({ ticketId, rating, comment })
					this.pendingRating = null
					this.ratingComment = ''
					uni.showToast({ title: '感谢评价', icon: 'none' })
				} catch (e) {
					uni.showToast({ title: (e && e.msg) || '评价失败，请稍后再试', icon: 'none' })
				} finally {
					this.ratingSending = false
				}
			},
			async sendHandoffMessage(text) {
				if (!this.conversationId || this.loading) return
				this.loading = true
				const historyInput = this.input
				this.input = ''
				try {
					const res = await aiHandoffMessage({ conversationId: this.conversationId, content: text })
					const saved = (res && res.data) || null
					if (saved) {
						const mapped = this.mapMessage(saved)
						if (!mapped.id || !this.messages.some((m) => m.id === mapped.id)) {
							this.messages.push(mapped)
						}
						if (mapped.id) this.lastHandoffMessageId = Math.max(this.lastHandoffMessageId || 0, mapped.id)
					}
					await this.fetchHandoffMessages()
					this.scrollBottom()
				} catch (e) {
					this.input = historyInput
					uni.showToast({ title: (e && e.msg) || '发送失败，请稍后再试', icon: 'none' })
				} finally {
					this.loading = false
					this.scrollBottom()
				}
			},
			async fetchHandoffMessages() {
				if (!this.conversationId || !this.isHandoffActive) return
				try {
					const res = await aiHandoffMessages(this.conversationId, this.lastHandoffMessageId || 0)
					const list = (res && res.data) || []
					let added = false
					list.forEach((raw) => {
						const m = this.mapMessage(raw)
						if (m.id && this.messages.some((x) => x.id === m.id)) return
						this.messages.push(m)
						added = true
						if (m.id) this.lastHandoffMessageId = Math.max(this.lastHandoffMessageId || 0, m.id)
					})
					if (added) this.scrollBottom()
				} catch (e) {
					// 消息轮询失败等下一轮
				}
			},
			mapMessage(m) {
				let sources = []
				try {
					sources = m.sourcesJson ? JSON.parse(m.sourcesJson) : []
				} catch (e) {
					sources = []
				}
				let meta = {}
				try {
					meta = m.metaJson ? JSON.parse(m.metaJson) : {}
				} catch (e) {
					meta = {}
				}
				const role = m.role === 'user' ? 'user'
					: m.role === 'agent' ? 'agent'
					: m.role === 'system' ? 'system' : 'assistant'
				return {
					id: m.id || 0,
					role,
					senderId: m.senderId || null,
					content: m.content || '',
					sources: Array.isArray(sources) ? sources : [],
					intent: meta.intent || '',
					products: meta.products || [],
					orderConfirm: meta.orderConfirm || null,
					storeSwitch: meta.storeSwitch || null,
					confirm: meta.confirm || null,
					cart: meta.cart || null,
					showCart: !!meta.showCart,
					orderInfo: meta.order || null,
					runId: m.runId || meta.runId || null
				}
			},
			async cancelHandoff() {
				if (!this.conversationId || this.cancellingHandoff) return
				this.cancellingHandoff = true
				try {
					const res = await aiHandoffCancel({ conversationId: this.conversationId })
					this.handoff = null
					this.pendingRating = null
					this.lastHandoffMessageId = 0
					this.stopHandoffPolling()
					this.closeHandoffSocket()
					const answer = res && res.data && res.data.answer
					if (answer) {
						this.messages.push({ role: 'assistant', content: answer })
						this.scrollBottom()
					}
				} catch (e) {
					uni.showToast({ title: (e && e.msg) || '取消转接失败，请稍后再试', icon: 'none' })
				} finally {
					this.cancellingHandoff = false
				}
			},
			async loadHistory(conversationId) {
				try {
					uni.setStorageSync('lastConversationId', conversationId)
					const res = await aiHistory(conversationId)
					const list = (res && res.data) || []
					if (!list.length) return
					let maxId = 0
					this.messages = list.map((m) => {
						const mapped = this.mapMessage(m)
						if (mapped.id) maxId = Math.max(maxId, mapped.id)
						return mapped
					})
					this.lastHandoffMessageId = maxId
					this.$nextTick(() => this.scrollBottom())
					this.refreshHandoffStatus(conversationId)
				} catch (e) {
					// 历史加载失败不阻塞新对话
				}
			},
			applyMeta(msg, data) {
				this.conversationId = data.conversationId || this.conversationId
				if (this.conversationId) {
					uni.setStorageSync('lastConversationId', this.conversationId)
				}
				msg.intent = data.intent || ''
				msg.products = data.products || []
				msg.sources = data.sources || []
				msg.confirm = data.confirm || null
				msg.orderConfirm = data.orderConfirm || null
				msg.storeSwitch = data.storeSwitch || null
				msg.cart = data.cart || null
				msg.order = data.order || null
				msg.runId = data.runId || null
				msg.showCart = msg.intent === 'cart' || msg.intent === 'add'
				msg.handoff = data.handoff || null
				if (data.handoff) {
					this.handoff = data.handoff
					this.pendingRating = null
					this.ensureHandoffSocket()
					if (!this.handoffWsConnected) this.startHandoffPolling()
					if (data.handoff.status === 'ACTIVE') this.loadHistory(this.conversationId)
				}
			},
			syncChat(text, msg) {
				return aiChat({ conversationId: this.conversationId, message: text })
					.then((res) => {
						this.applyMeta(msg, res.data || {})
						msg.content = (res.data && res.data.answer) || '我暂时没想好，换个问法试试？'
					})
					.catch((err) => {
						msg.content = (err && err.msg) || '网络开小差了，稍后再试'
					})
			},
			streamChat(text, msg) {
				const token = store.state.token || ''
				return fetch(baseUrl + '/user/ai/chat/stream', {
					method: 'POST',
					headers: {
						'Content-Type': 'application/json',
						authentication: token
					},
					body: JSON.stringify({ conversationId: this.conversationId, message: text })
				}).then((res) => {
					if (res.status === 401) {
						store.commit('setToken', '')
						uni.reLaunch({ url: '/pages/login/index' })
						throw new Error('login expired')
					}
					if (!res.ok || !res.body) throw new Error('stream not available')
					const reader = res.body.getReader()
					const decoder = new TextDecoder('utf-8')
					let buffer = ''
					const consume = (block) => {
						let event = 'message'
						const data = []
						block.split('\n').forEach((line) => {
							if (line.indexOf('event:') === 0) event = line.slice(6).trim()
							else if (line.indexOf('data:') === 0) data.push(line.slice(5).replace(/^\s/, ''))
						})
						const payload = data.join('\n')
						if (event === 'meta') {
							try { this.applyMeta(msg, JSON.parse(payload)) } catch (e) {}
						} else if (event === 'delta') {
							this.pushDelta(msg, payload)
						} else if (event === 'done') {
						} else if (event === 'error') {
							throw new Error(payload || 'stream error')
						}
					}
					const pump = () => reader.read().then(({ done, value }) => {
						if (done) {
							if (buffer.trim()) consume(buffer)
							return
						}
						buffer += decoder.decode(value, { stream: true }).replace(/\r/g, '')
						let idx
						while ((idx = buffer.indexOf('\n\n')) >= 0) {
							consume(buffer.slice(0, idx))
							buffer = buffer.slice(idx + 2)
						}
						return pump()
					})
					return pump()
						.then(() => this.waitQueue())
						.then(() => new Promise((resolve) => setTimeout(resolve, 120)))
				})
			},
			pushDelta(msg, text) {
				this._deltaMsg = msg
				this._deltaQueue = (this._deltaQueue || '') + text
				if (this._typer) return
				this._typer = setInterval(() => {
					if (!this._deltaQueue || !this._deltaMsg) {
						clearInterval(this._typer)
						this._typer = null
						return
					}
					this._deltaMsg.content += this._deltaQueue.slice(0, 2)
					this._deltaQueue = this._deltaQueue.slice(2)
					this.scrollBottom()
				}, 24)
			},
			waitQueue() {
				return new Promise((resolve) => {
					const timer = setInterval(() => {
						if (!this._deltaQueue) {
							clearInterval(timer)
							resolve()
						}
					}, 40)
				})
			},
			comboItems(m) {
				if (m.products && m.products.length) return m.products
				if (m.confirm && Array.isArray(m.confirm.items)) return m.confirm.items
				return []
			},
			comboTotal(m) {
				const total = (this.comboItems(m)).reduce((sum, p) => sum + Number(p.price || 0) * Number(p.quantity || 1), 0)
				return total.toFixed(2)
			},
			async addCombo(m) {
				const items = this.comboItems(m)
				if (this.adding || !items.length) return
				this.adding = true
				let cart = null
				try {
					for (const p of items) {
						const res = await aiCartAdd({ dishId: p.id, quantity: p.quantity || 1 })
						cart = (res.data && res.data.cart) || cart
					}
					m.comboAdded = true
					await this.syncCart()
					this.messages.push({
						role: 'assistant',
						content: `已把 ${items.length} 道菜加入购物车，现在共 ${cart ? cart.count : 0} 件，合计 ¥${cart ? cart.total : 0}。需要我帮你继续配吗？`,
						cart,
						showCart: true
					})
				} catch (err) {
					uni.showToast({ title: (err && err.msg) || '加购失败', icon: 'none' })
				} finally {
					this.adding = false
					this.scrollBottom()
				}
			},
			async confirmStoreSwitch(m) {
				const sw = m.storeSwitch
				if (!sw || this.adding) return
				this.adding = true
				uni.showLoading({ title: '切换中' })
				try {
					const res = await aiStoreSwitch({
						conversationId: this.conversationId,
						storeId: sw.storeId,
						confirm: true
					})
					const d = (res && res.data) || {}
					uni.setStorageSync('currentStoreId', d.storeId || sw.storeId)
					uni.setStorageSync('currentStoreName', d.storeName || sw.storeName)
					m.storeSwitch = null
					// 切店后旧门店的商品卡/确认卡不再可操作，避免误加购
					this.messages.forEach((mm) => {
						if (mm.role === 'assistant') {
							mm.products = []
							mm.confirm = null
							mm.orderConfirm = null
							mm.cart = null
						}
					})
					this.messages.push({
						role: 'assistant',
						content: d.message || `已切换到「${sw.storeName}」，购物车已清空`,
						quick: false
					})
					await this.syncCart()
				} catch (err) {
					uni.showToast({ title: (err && err.msg) || '切换失败', icon: 'none' })
				} finally {
					this.adding = false
					uni.hideLoading()
					this.scrollBottom()
				}
			},
			addCart(confirm) {
				if (this.adding) return
				this.adding = true
				const payload = { quantity: confirm.quantity || 1 }
				if (confirm.type === 'setmeal') {
					payload.setmealId = confirm.id
				} else {
					payload.dishId = confirm.id
				}
				aiCartAdd(payload)
					.then(async (res) => {
						const cart = (res.data && res.data.cart) || {}
						await this.syncCart()
						this.messages.push({
							role: 'assistant',
							content: `已加入购物车，现在共 ${cart.count || 0} 件，合计 ¥${cart.total || 0}。需要我帮你继续配菜吗？`,
							cart,
							showCart: true
						})
						this.messages.forEach((m) => {
							if (m.confirm === confirm) m.confirm = null
						})
					})
					.catch((err) => {
						uni.showToast({ title: (err && err.msg) || '加购失败', icon: 'none' })
					})
					.finally(() => {
						this.adding = false
						this.scrollBottom()
					})
			}
		}
	}
</script>

<style lang="scss" scoped>
	.ai-page {
		min-height: 100vh;
		height: 100vh;
		display: flex;
		flex-direction: column;
		background: linear-gradient(180deg, #f4f1ff 0%, #f7f8fa 42%, #f7f8fa 100%);
	}
	.ai-head {
		background: #fff;
		color: #1f2937;
		border-bottom: 1rpx solid #f0f1f4;
		box-shadow: 0 4rpx 16rpx rgba(15, 23, 42, .05);
	}
	.head-row {
		height: 112rpx;
		display: flex;
		align-items: center;
		padding: 0 26rpx;
	}
	.back {
		width: 60rpx;
		font-size: 56rpx;
		line-height: 1;
		color: #1f2937;
	}
	.head-title { flex: 1; text-align: center; }
	.title { font-size: 34rpx; font-weight: 800; letter-spacing: 2rpx; color: #1f2937; }
	.sub { font-size: 20rpx; color: #9ca3af; margin-top: 4rpx; }
	.head-spark { display: flex; align-items: center; gap: 4rpx; width: 96rpx; justify-content: flex-end; }
	.record-ico { width: 30rpx; height: 30rpx; }
	.record-text { font-size: 23rpx; color: #6b7280; }

	.chat-scroll { flex: 1; height: 0; }
	.handoff-banner {
		display: flex; align-items: center; gap: 16rpx;
		margin: 16rpx 24rpx 0;
		background: #fff7e6;
		border: 1rpx solid #f3d19e;
		border-radius: 18rpx;
		padding: 18rpx 22rpx;
	}
	.hb-main { flex: 1; min-width: 0; }
	.hb-title { font-size: 27rpx; font-weight: 800; color: #8a5a00; }
	.hb-sub { margin-top: 6rpx; font-size: 22rpx; color: #7a6a55; line-height: 1.5; }
	.hb-cancel {
		flex-shrink: 0;
		font-size: 22rpx; color: #8a5a00;
		border: 1rpx solid #e8c98a; border-radius: 999rpx;
		padding: 10rpx 20rpx; background: #fff;
	}
	.chat-inner { padding: 26rpx 24rpx 150rpx; }
	.msg { display: flex; margin-bottom: 26rpx; align-items: flex-start; }
	.msg.user { flex-direction: row-reverse; }
	.avatar {
		width: 64rpx; height: 64rpx; border-radius: 20rpx;
		background: #fff8ea;
		color: #2f2a3a; font-size: 30rpx;
		display: flex; align-items: center; justify-content: center;
		margin-right: 14rpx; flex-shrink: 0;
		overflow: hidden;
	}
	.avatar-img { width: 64rpx; height: 64rpx; }
	.agent-avatar {
		background: #e6f7ef;
	}
	.agent-letter { color: #0b7a53; font-weight: 800; font-size: 28rpx; }
	.user-avatar {
		margin-right: 0; margin-left: 14rpx;
		background: #d9b46a;
	}
	.avatar-letter { color: #fff; font-weight: 800; }
	.msg.system { justify-content: center; margin: 16rpx 0; }
	.msg.system .bubble-wrap { max-width: 640rpx; }
	.msg.system .bubble {
		background: #eef0f4; box-shadow: none; border-radius: 999rpx;
		padding: 10rpx 24rpx;
	}
	.msg.system .answer { font-size: 22rpx; color: #6b7280; }
	.msg.system .copy-line { display: none; }
	.bubble-wrap { max-width: 600rpx; }
	.msg.user .bubble-wrap { max-width: 540rpx; }
	.bubble {
		background: #fff;
		border-radius: 8rpx 26rpx 26rpx 26rpx;
		padding: 22rpx 24rpx;
		box-shadow: 0 6rpx 20rpx rgba(15, 23, 42, .05);
	}
	.msg.user .bubble {
		background: #e8dcc4;
		border-radius: 26rpx 8rpx 26rpx 26rpx;
		color: #3b2f1f;
	}
	.answer { font-size: 27rpx; line-height: 1.65; color: #1f2937; white-space: pre-wrap; }
	.msg.user .answer { color: #3b2f1f; }
	.cursor { color: #b08a4a; font-size: 24rpx; margin-left: 2rpx; animation: blink 1s infinite; }
	@keyframes blink { 0%, 45% { opacity: 1; } 50%, 100% { opacity: 0; } }
	.typing { color: #7c6cff; font-size: 25rpx; }

	.sources { display: flex; flex-wrap: wrap; gap: 8rpx; margin-top: 10rpx; align-items: center; }
	.source-label { font-size: 19rpx; color: #9ca3af; }
	.source {
		font-size: 19rpx; color: #6d5ef0;
		background: #eeeaff; padding: 4rpx 10rpx; border-radius: 8rpx;
	}
	.products { margin-top: 14rpx; display: flex; flex-direction: column; gap: 12rpx; }
	.product {
		background: #fff; border-radius: 22rpx; padding: 14rpx;
		display: flex; box-shadow: 0 6rpx 18rpx rgba(15, 23, 42, .05);
	}
	.p-img { width: 106rpx; height: 106rpx; border-radius: 14rpx; background: #f3f4f6; }
	.p-info { flex: 1; margin-left: 16rpx; min-width: 0; }
	.p-name { font-size: 27rpx; font-weight: 700; color: #111827; }
	.p-desc {
		font-size: 21rpx; color: #9ca3af; margin-top: 4rpx;
		overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
	}
	.p-bottom { display: flex; align-items: center; justify-content: space-between; margin-top: 8rpx; }
	.p-price { color: #ef4444; font-size: 28rpx; font-weight: 800; }
	.p-qty { color: #ef4444; font-size: 24rpx; font-weight: 700; margin-left: 6rpx; }
	.p-add { font-size: 21rpx; color: #fff; background: #ffc200; border-radius: 20rpx; padding: 4rpx 16rpx; }
	.combo-add { padding: 0 0 12rpx; }
	.combo-btn { width: 100%; height: 72rpx; line-height: 72rpx; border-radius: 36rpx; background: linear-gradient(135deg, #7c6cff, #5b4bdb); color: #fff; font-size: 26rpx; font-weight: 600; border: none; }

	.confirm {
		margin-top: 14rpx; background: #fff8e5;
		border: 2rpx solid #ffe2a0; border-radius: 22rpx; padding: 18rpx;
	}
	.confirm-title { font-size: 25rpx; font-weight: 700; color: #92400e; margin-bottom: 12rpx; }
	.confirm-row { display: flex; align-items: center; }
	.c-img { width: 88rpx; height: 88rpx; border-radius: 12rpx; }
	.c-info { margin-left: 14rpx; }
	.c-name { font-size: 26rpx; font-weight: 700; color: #111827; }
	.c-sub { font-size: 22rpx; color: #ef4444; margin-top: 4rpx; }
	.confirm-btns { display: flex; gap: 14rpx; margin-top: 16rpx; }
	.c-ghost, .c-main {
		flex: 1; height: 66rpx; line-height: 66rpx; border-radius: 33rpx;
		font-size: 24rpx; margin: 0; padding: 0;
	}
	.c-ghost { background: #fff; color: #6b7280; border: 2rpx solid #e5e7eb; }
	.c-main { background: #ffc200; color: #111827; font-weight: 700; }

	.cart-tip {
		margin-top: 12rpx; font-size: 21rpx; color: #6b7280;
		background: #f3f4f6; border-radius: 16rpx; padding: 12rpx 16rpx;
	}
	.cart-link { color: #6d5ef0; margin-left: 10rpx; }

	.quick-list { display: flex; flex-wrap: wrap; gap: 12rpx; margin-top: 14rpx; }
	.quick {
		font-size: 21rpx; color: #4b5563; background: #fff;
		border: 2rpx solid #eee; border-radius: 26rpx; padding: 10rpx 18rpx;
	}

	.chat-end { height: 10rpx; }
	.composer {
		position: fixed; left: 0; right: 0; bottom: 0;
		background: rgba(255, 255, 255, .96);
		padding: 16rpx 24rpx calc(20rpx + env(safe-area-inset-bottom));
		display: flex; align-items: center; gap: 14rpx;
		box-shadow: 0 -8rpx 24rpx rgba(15, 23, 42, .06);
	}
	.input {
		flex: 1; height: 76rpx; background: #f3f4f6; border-radius: 38rpx;
		padding: 0 26rpx; font-size: 26rpx;
	}
	.send {
		width: 76rpx; height: 76rpx; border-radius: 50%;
		background: linear-gradient(145deg, #8a7cff, #5b4bdb);
		color: #fff; font-size: 38rpx; font-weight: 700;
		display: flex; align-items: center; justify-content: center;
	}
	.send.disabled { opacity: .45; }

	.order-confirm {
		margin: 12rpx 0 2rpx 88rpx;
		background: #fffdf5;
		border: 1rpx solid #ffe3a3;
		border-radius: 16rpx;
		padding: 18rpx 20rpx;
	}
	.oc-title { font-size: 28rpx; font-weight: 700; color: #3a3a45; }
	.oc-sub { margin-top: 8rpx; font-size: 23rpx; color: #8a8a99; line-height: 1.6; }
	.oc-item { display: flex; justify-content: space-between; margin-top: 12rpx; font-size: 24rpx; color: #4b4b57; }
	.oc-price { color: #3a3a45; font-weight: 600; }
	.oc-line { margin-top: 12rpx; font-size: 22rpx; color: #9a9aa8; }
	.oc-total { margin-top: 8rpx; text-align: right; font-size: 30rpx; font-weight: 700; color: #f56c2d; }
	.oc-addr { margin-top: 10rpx; font-size: 22rpx; color: #777786; line-height: 1.5; }
	.oc-main {
		margin-top: 16rpx; height: 70rpx; line-height: 70rpx;
		border-radius: 35rpx; background: #ffc200; color: #1f2430;
		font-size: 26rpx; font-weight: 700;
	}
	.oc-link { display: block; margin-top: 10rpx; text-align: right; font-size: 22rpx; color: #7c6cff; }
	.copy-line {
		margin: 2rpx 0 8rpx 88rpx;
		font-size: 20rpx;
		color: #b0b0be;
	}
	.fb-line { margin: 0 0 8rpx 88rpx; display: flex; align-items: center; gap: 14rpx; font-size: 20rpx; color: #b0b0be; }
	.fb-btn { color: #7c6cff; padding: 2rpx 8rpx; border: 1rpx solid #e2ddff; border-radius: 8rpx; }
	.history-mask { position: fixed; inset: 0; background: rgba(17,24,39,.38); z-index: 90; }
	.history-panel { position: absolute; right: 0; top: 0; bottom: 0; width: 560rpx; background: #fff; border-radius: 28rpx 0 0 28rpx; padding: 30rpx 24rpx; display: flex; flex-direction: column; }
	.hp-head { display: flex; justify-content: space-between; align-items: center; padding-bottom: 18rpx; border-bottom: 1px solid #f1f2f4; }
	.hp-title { font-size: 32rpx; font-weight: 800; color: #1f2937; }
	.hp-new { font-size: 22rpx; color: #b88600; }
	.hp-list { flex: 1; height: 0; margin-top: 10rpx; }
	.hp-item { padding: 22rpx 6rpx; border-bottom: 1px solid #f5f6f8; }
	.hp-item-title { font-size: 25rpx; font-weight: 700; color: #1f2937; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
	.hp-item-sub { font-size: 21rpx; color: #9ca3af; margin-top: 6rpx; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
	.hp-item-meta { font-size: 19rpx; color: #c4c8ce; margin-top: 4rpx; }
	.hp-empty { padding: 80rpx 20rpx; text-align: center; font-size: 22rpx; color: #9ca3af; }
.store-switch-card { margin-top: 16rpx; background: #fff7e6; border: 1rpx solid #f3d19e; border-radius: 18rpx; padding: 22rpx; }
.ss-title { font-size: 30rpx; font-weight: 700; color: #8a5a00; }
.ss-desc { margin-top: 10rpx; font-size: 26rpx; color: #5b4636; line-height: 1.6; }
.ss-warn { margin-top: 10rpx; font-size: 24rpx; color: #c0392b; line-height: 1.5; }
.ss-btns { display: flex; gap: 16rpx; margin-top: 18rpx; }
.ss-ghost, .ss-main { flex: 1; height: 66rpx; line-height: 66rpx; border-radius: 999rpx; font-size: 26rpx; padding: 0; }
.ss-ghost { background: #fff; color: #8a5a00; border: 1rpx solid #e8c98a; }
.ss-main { background: #ffc200; color: #2b2b2b; border: none; }

	.rate-card { margin: 16rpx 20rpx 0; background: linear-gradient(135deg, #fffaf0, #fff4d6); border: 2rpx solid #ffe2a0; border-radius: 24rpx; padding: 22rpx 24rpx; display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 16rpx; }
	.rate-main { min-width: 0; flex: 1; }
	.rate-title { font-size: 27rpx; font-weight: 800; color: #7c4a00; }
	.rate-sub { margin-top: 6rpx; font-size: 21rpx; color: #9a7b45; line-height: 1.5; }
	.rate-btns { display: flex; gap: 12rpx; flex-shrink: 0; }
	.rate-btn { height: 58rpx; line-height: 58rpx; padding: 0 22rpx; border-radius: 30rpx; font-size: 23rpx; margin: 0; }
	.rate-btn.good { background: #10b981; color: #fff; }
	.rate-btn.bad { background: #fff; color: #6b7280; border: 2rpx solid #e5e7eb; }
	.rate-input { width: 100%; box-sizing: border-box; min-height: 76rpx; margin-top: 4rpx; padding: 14rpx 18rpx; border-radius: 16rpx; background: rgba(255,255,255,.86); border: 2rpx solid #f1d28f; font-size: 22rpx; color: #5b4636; line-height: 1.5; }
	.handoff-banner + .rate-card { margin-top: 12rpx; }
</style>
