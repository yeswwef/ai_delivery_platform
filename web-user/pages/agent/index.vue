<template>
	<view class="agent-page">
		<view class="head" :style="{ paddingTop: statusBarHeight + 'px' }">
			<view class="back" @click="goBack">‹</view>
			<view class="head-title">
				<view class="title">真香任务管家</view>
				<view class="sub">一句话交给 Agent，审批后执行</view>
			</view>
		</view>

		<scroll-view class="body" scroll-y>
			<view class="create-card">
				<view class="create-title">要办什么？</view>
				<textarea v-model="message" class="input" placeholder="例如：取消最近一笔订单" maxlength="80" />
				<view class="examples">
					<text v-for="e in examples" :key="e" class="example" @click="message = e">{{ e }}</text>
				</view>
				<button class="submit" :loading="creating" @click="create">创建任务</button>
			</view>

			<view class="collab-card">
				<view class="create-title">多智能体协作</view>
				<textarea v-model="collabMessage" class="input" placeholder="例如：查最近订单，判断能不能取消，并给退款建议" maxlength="120" />
				<button class="collab-btn" :loading="collabing" @click="runCollab">让专家团队分析</button>
				<view v-if="collabResult" class="collab-result">
					<view class="collab-plan">{{ collabResult.plan }}</view>
					<view v-for="a in collabResult.agents" :key="a.role" class="collab-agent">
						<view class="collab-role">{{ a.roleName }}</view>
						<view class="collab-answer">{{ a.answer }}</view>
					</view>
					<view class="collab-final">汇总：{{ collabResult.result }}</view>
				</view>
			</view>

			<view v-if="runs.length" class="section">
				<view class="section-title">我的任务</view>
				<view v-for="r in runs" :key="r.id" class="run-row" @click="openRun(r.id)">
					<view class="run-main">
						<view class="run-title">{{ r.title }}</view>
						<view class="run-meta">{{ statusText(r.status) }} · {{ riskText(r.riskLevel) }} · {{ shortTime(r.createdAt) }}</view>
					</view>
					<text class="chev">›</text>
				</view>
			</view>

			<view class="section">
				<view class="section-title">定时任务</view>
				<view class="sched-create">
					<input class="sched-input" v-model="scheduleMessage" placeholder="每天要做什么，如：每天9点催单" />
					<input class="sched-time" v-model="scheduleTime" placeholder="09:00" />
					<button class="sched-btn" @click="addSchedule">添加</button>
				</view>
				<view v-for="s in schedules" :key="s.id" class="sched-row">
					<view class="sched-main">
						<view class="sched-title">{{ s.title }}</view>
						<view class="sched-meta">每天 {{ s.runTime }} · 下次 {{ shortTime(s.nextRunAt) }}</view>
					</view>
					<text v-if="s.status === 'ACTIVE'" class="sched-cancel" @click="cancelSchedule(s.id)">取消</text>
					<text v-else class="sched-done">已取消</text>
				</view>
			</view>

			<view v-if="detail" class="section">
				<view class="section-title">任务详情</view>
				<view class="detail-head">
					<view class="detail-title">{{ detail.run.title }}</view>
					<view class="badge" :class="'st-' + detail.run.status">{{ statusText(detail.run.status) }}</view>
				</view>
				<view class="detail-sub">任务号 {{ detail.run.runNo }} · 风险 {{ riskText(detail.run.riskLevel) }}<text v-if="specialistText"> · {{ specialistText }}</text></view>

				<view v-if="detail.run.status === 'WAITING_CONFIRM'" class="pick">
					<view class="pick-title">要操作哪一笔？先选订单，再确认执行</view>
					<view v-for="o in candidates" :key="o.id" class="pick-row" @click="pickOrder(o.id)">
						<view class="pick-main">
							<view class="pick-number">{{ o.number }}</view>
							<view class="pick-meta">{{ orderStatusText(o) }} · ¥{{ o.amount }}</view>
						</view>
						<text class="pick-go">选这单</text>
					</view>
					<view v-if="!candidates.length" class="pick-empty">没有可操作订单</view>
				</view>

				<view v-if="detail.run.intent === 'CREATE_ORDER' && cartPreview" class="cart-preview">
					<view class="cart-title">将创建订单</view>
					<view class="cart-line">商品 {{ cartPreview.count }} 件 · 合计 ¥{{ cartPreview.total }}</view>
					<view class="cart-line">送到 {{ cartPreview.addressLine || '未选择地址' }}</view>
				</view>

				<view class="steps">
					<view v-for="s in detail.steps" :key="s.id" class="step">
						<view class="dot" :class="'dot-' + s.status"></view>
						<view class="step-body">
							<view class="step-title">{{ s.stepNo }}. {{ s.title }}</view>
							<view class="step-meta">{{ s.toolName }} · {{ statusText(s.status) }}</view>
							<view v-if="s.resultJson" class="step-result">{{ s.resultJson }}</view>
						</view>
					</view>
				</view>

				<view v-if="detail.run.status === 'WAITING_APPROVAL'" class="approval">
					<view class="approval-title">这一步会修改真实数据，需要你确认</view>
					<view class="approval-actions">
						<button class="ghost" @click="cancelRun">取消任务</button>
						<button class="primary" :loading="acting" @click="approveRun">确认执行</button>
					</view>
				</view>

				<view v-if="detail.actions && detail.actions.length" class="actions">
					<view class="actions-title">执行动作</view>
					<view v-for="a in detail.actions" :key="a.id" class="action">
						<view class="action-main">
							<view class="action-name">{{ actionTypeText(a.actionType) }}<text v-if="a.targetId"> · {{ a.targetId }}</text></view>
							<view class="action-meta">{{ actionStatusText(a.status) }} · {{ actionTime(a.createdAt) }}</view>
							<view v-if="a.errorMessage" class="action-error">{{ a.errorMessage }}</view>
						</view>
						<text class="action-badge" :class="'act-' + a.status">{{ actionStatusText(a.status) }}</text>
					</view>
				</view>

				<view class="timeline">
					<view v-for="e in detail.events" :key="e.id" class="event">
						<text class="event-time">{{ shortTime(e.createdAt) }}</text>
						<text class="event-msg">{{ e.message }}</text>
					</view>
				</view>
			</view>

			<view v-if="!loading && !runs.length" class="empty">还没有任务，先让 Agent 帮你办一件事。</view>
		</scroll-view>
	</view>
</template>

<script>
	import store from '../../store'
		import { agentRuns, agentCreate, agentDetail, agentSelect, agentApprove, agentCancel, agentSchedules, agentScheduleCreate, agentScheduleCancel, agentCollab } from '../api/api'

	const RUN_STATUS = {
		PLANNING: '规划中',
		WAITING_CONFIRM: '待选订单',
		WAITING_APPROVAL: '待确认',
		PENDING: '待执行',
		EXECUTING: '执行中',
		SUCCEEDED: '已完成',
		FAILED: '失败',
		CANCELLED: '已取消'
	}

	export default {
		data() {
			return {
				statusBarHeight: 0,
				message: '',
				creating: false,
				acting: false,
				loading: false,
				runs: [],
				schedules: [],
				scheduleMessage: '每天9点催单',
				scheduleTime: '09:00',
				collabMessage: '帮我查最近订单，判断能不能取消，并给退款建议',
				collabing: false,
				collabResult: null,
				detail: null,
				examples: ['取消最近一笔订单', '催一下最近订单', '用购物车下单', '申请退款']
			}
		},
		computed: {
			candidates() {
				return (this.detail && this.detail.context && this.detail.context.candidates) || []
			},
			cartPreview() {
				return (this.detail && this.detail.context && this.detail.context.cart) || null
			},
			specialistText() {
				const s = this.detail && this.detail.context && this.detail.context.specialist
				return { ORDER_AGENT: '订单专家', URGE_AGENT: '履约专家', REFUND_AGENT: '售后专家' }[s] || '通用助手'
			}
		},
		onLoad() {
			// #ifdef H5
			this.statusBarHeight = 0
			if (!store.state.token) {
				uni.reLaunch({ url: '/pages/login/index' })
				return
			}
			// #endif
			this.loadRuns()
			this.loadSchedules()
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
			statusText(status) {
				return RUN_STATUS[status] || status || '-'
			},
			riskText(risk) {
				return risk === 'HIGH' ? '高风险' : '低风险'
			},
			orderStatusText(order) {
				const pay = order.payStatus === 1 ? '已支付' : '未支付'
				const map = { 1: '待付款', 2: '待接单', 3: '已接单', 4: '派送中', 5: '已完成', 6: '已取消' }
				return `${map[order.status] || order.status} · ${pay}`
			},
			shortTime(value) {
				if (!value) return '-'
				if (Array.isArray(value)) {
					const [y, m, d, h, min] = value
					const pad = n => String(n || 0).padStart(2, '0')
					return `${y}-${pad(m)}-${pad(d)} ${pad(h)}:${pad(min)}`
				}
				return String(value).replace('T', ' ').slice(0, 16)
			},
			actionTypeText(type) {
				const map = {
					resolveOrder: '定位订单',
					validateCancel: '校验取消',
					cancelOrder: '取消订单',
					validateRefund: '校验退款',
					createRefundRequest: '提交退款申请',
					recordUrge: '记录催单',
					createOrder: '创建订单'
				}
				return map[type] || type || '-'
			},
			actionStatusText(status) {
				return { SUCCESS: '成功', FAILED: '失败', RUNNING: '执行中' }[status] || status || '-'
			},
			actionTime(value) {
				if (!value) return '-'
				if (Array.isArray(value)) {
					const [y, m, d, h, min, s] = value
					const pad = n => String(n || 0).padStart(2, '0')
					return `${pad(h)}:${pad(min)}:${pad(s)}`
				}
				return String(value).replace('T', ' ').slice(11, 19)
			},
			async loadRuns() {
				this.loading = true
				try {
					const res = await agentRuns()
					if (res.code === 1) this.runs = res.data || []
				} finally {
					this.loading = false
				}
			},
			async runCollab() {
				const text = (this.collabMessage || '').trim()
				if (!text) {
					uni.showToast({ title: '先填要分析什么', icon: 'none' })
					return
				}
				this.collabing = true
				this.collabResult = null
				try {
					const res = await agentCollab(text)
					if (res.code !== 1) throw new Error(res.msg || '协作失败')
					this.collabResult = res.data
				} catch (e) {
					uni.showToast({ title: e.message || '协作失败', icon: 'none' })
				} finally {
					this.collabing = false
				}
			},
			async loadSchedules() {
				try {
					const res = await agentSchedules()
					if (res.code === 1) this.schedules = res.data || []
				} catch (e) {}
			},
			async addSchedule() {
				const text = (this.scheduleMessage || '').trim()
				if (!text) {
					uni.showToast({ title: '先填要定时做什么', icon: 'none' })
					return
				}
				try {
					const res = await agentScheduleCreate(text, this.scheduleTime || '09:00')
					if (res.code !== 1) throw new Error(res.msg || '创建失败')
					uni.showToast({ title: '已添加', icon: 'success' })
					await this.loadSchedules()
				} catch (e) {
					uni.showToast({ title: e.message || '创建失败', icon: 'none' })
				}
			},
			async cancelSchedule(id) {
				try {
					await agentScheduleCancel(id)
					await this.loadSchedules()
				} catch (e) {}
			},
			async create() {
				const text = (this.message || '').trim()
				if (!text) {
					uni.showToast({ title: '先说要办什么', icon: 'none' })
					return
				}
				this.creating = true
				try {
					const res = await agentCreate(text)
					if (res.code !== 1) {
						uni.showToast({ title: res.msg || '创建失败', icon: 'none' })
						return
					}
					this.message = ''
					this.detail = null
					await this.loadRuns()
					await this.openRun(res.data.id)
				} finally {
					this.creating = false
				}
			},
			async openRun(id) {
				const res = await agentDetail(id)
				if (res.code === 1) this.detail = res.data
			},
			async pickOrder(orderId) {
				this.acting = true
				try {
					const res = await agentSelect(this.detail.run.id, orderId)
					if (res.code !== 1) {
						uni.showToast({ title: res.msg || '选择失败', icon: 'none' })
						return
					}
					this.detail = res.data
					await this.loadRuns()
				} finally {
					this.acting = false
				}
			},
			async approveRun() {
				this.acting = true
				try {
					const res = await agentApprove(this.detail.run.id, { approverName: '用户本人', comment: 'H5 任务中心确认' })
					if (res.code === 1) {
						uni.showToast({ title: '已确认执行', icon: 'none' })
						this.detail = null
						await this.loadRuns()
						await this.openRun(res.data.run.id)
					} else {
						uni.showToast({ title: res.msg || '执行失败', icon: 'none' })
					}
				} finally {
					this.acting = false
				}
			},
			async cancelRun() {
				const res = await agentCancel(this.detail.run.id, '用户取消')
				if (res.code === 1) {
					uni.showToast({ title: '任务已取消', icon: 'none' })
					this.detail = null
					await this.loadRuns()
				}
			}
		}
	}
</script>

<style lang="scss">
	.agent-page { min-height: 100vh; background: #f5f6f8; }
	.head {
		display: flex; align-items: center; padding: 12rpx 30rpx 20rpx;
		background: linear-gradient(135deg, #6d5ef0 0%, #8d7bff 100%);
		color: #fff;
	}
	.back { width: 56rpx; font-size: 52rpx; color: #fff; line-height: 1; }
	.head-title { flex: 1; text-align: center; padding-right: 56rpx; }
	.title { font-size: 38rpx; font-weight: 700; }
	.sub { margin-top: 6rpx; font-size: 22rpx; opacity: .85; }
	.body { height: calc(100vh - 120rpx); padding: 24rpx; box-sizing: border-box; }
	.create-card { background: #fff; border-radius: 28rpx; padding: 28rpx; box-shadow: 0 10rpx 30rpx rgba(17, 24, 39, .05); }
	.create-title { font-size: 30rpx; font-weight: 700; color: #111827; margin-bottom: 16rpx; }
	.input { width: 100%; height: 120rpx; background: #f7f8fa; border-radius: 18rpx; padding: 18rpx; font-size: 27rpx; box-sizing: border-box; }
	.examples { display: flex; flex-wrap: wrap; margin: 14rpx 0 8rpx; }
	.example { font-size: 23rpx; color: #6d5ef0; background: #f0edff; padding: 8rpx 14rpx; border-radius: 20rpx; margin: 0 10rpx 10rpx 0; }
	.submit { margin-top: 12rpx; background: #f7b500; color: #1f2937; border-radius: 24rpx; font-size: 28rpx; font-weight: 700; }
	.section { margin-top: 26rpx; background: #fff; border-radius: 28rpx; padding: 24rpx; }
	.section-title { font-size: 28rpx; font-weight: 700; color: #111827; margin-bottom: 16rpx; }
	.run-row { display: flex; align-items: center; padding: 18rpx 0; border-top: 1rpx solid #f1f2f4; }
	.run-main { flex: 1; }
	.run-title { font-size: 27rpx; color: #111827; font-weight: 600; }
	.run-meta { margin-top: 6rpx; font-size: 22rpx; color: #9ca3af; }
	.chev { font-size: 38rpx; color: #c4c8d0; }
	.detail-head { display: flex; align-items: center; justify-content: space-between; }
	.detail-title { font-size: 30rpx; font-weight: 700; color: #111827; flex: 1; }
	.badge { font-size: 21rpx; padding: 6rpx 12rpx; border-radius: 16rpx; background: #f0edff; color: #6d5ef0; }
	.badge.st-SUCCEEDED { background: #e8f8ef; color: #10b981; }
	.badge.st-FAILED, .badge.st-CANCELLED { background: #fef2f2; color: #ef4444; }
	.detail-sub { margin-top: 8rpx; font-size: 21rpx; color: #9ca3af; }
	.pick { margin-top: 18rpx; background: #fff7ed; border: 1rpx solid #fed7aa; border-radius: 20rpx; padding: 20rpx; }
	.pick-title { font-size: 24rpx; color: #9a3412; margin-bottom: 12rpx; }
	.pick-row { display: flex; align-items: center; padding: 16rpx 0; border-top: 1rpx solid #ffedd5; }
	.pick-main { flex: 1; }
	.pick-number { font-size: 25rpx; color: #111827; font-weight: 600; }
	.pick-meta { margin-top: 4rpx; font-size: 21rpx; color: #9ca3af; }
	.pick-go { font-size: 22rpx; color: #fff; background: #6d5ef0; border-radius: 18rpx; padding: 8rpx 16rpx; }
	.pick-empty { font-size: 22rpx; color: #9ca3af; padding: 10rpx 0; }
	.cart-preview { margin-top: 16rpx; background: #f0fdf4; border: 1rpx solid #bbf7d0; border-radius: 18rpx; padding: 18rpx; }
	.cart-title { font-size: 24rpx; color: #166534; font-weight: 700; }
	.cart-line { margin-top: 6rpx; font-size: 22rpx; color: #4b5563; }
	.steps { margin-top: 18rpx; }
	.step { display: flex; padding: 14rpx 0; }
	.dot { width: 20rpx; height: 20rpx; border-radius: 50%; background: #d1d5db; margin: 8rpx 16rpx 0 0; flex: none; }
	.dot-SUCCEEDED { background: #10b981; }
	.dot-FAILED { background: #ef4444; }
	.dot-RUNNING { background: #f7b500; }
	.step-title { font-size: 25rpx; color: #111827; font-weight: 600; }
	.step-meta { margin-top: 4rpx; font-size: 21rpx; color: #9ca3af; }
	.step-result { margin-top: 8rpx; font-size: 21rpx; color: #6b7280; background: #f7f8fa; border-radius: 12rpx; padding: 10rpx; word-break: break-all; }
	.approval { margin-top: 18rpx; background: #fffbeb; border: 1rpx solid #fde68a; border-radius: 20rpx; padding: 20rpx; }
	.approval-title { font-size: 24rpx; color: #92400e; }
	.approval-actions { display: flex; gap: 16rpx; margin-top: 16rpx; }
	.ghost { flex: 1; background: #fff; color: #6b7280; border-radius: 20rpx; font-size: 26rpx; }
	.primary { flex: 1; background: #f7b500; color: #1f2937; border-radius: 20rpx; font-size: 26rpx; font-weight: 700; }
	.actions { margin-top: 18rpx; border-top: 1rpx dashed #e5e7eb; padding-top: 14rpx; }
	.actions-title { font-size: 24rpx; font-weight: 700; color: #374151; margin-bottom: 8rpx; }
	.action { display: flex; align-items: center; padding: 12rpx 0; border-top: 1rpx solid #f3f4f6; }
	.action-main { flex: 1; }
	.action-name { font-size: 23rpx; color: #111827; }
	.action-meta { margin-top: 4rpx; font-size: 20rpx; color: #9ca3af; }
	.action-error { margin-top: 4rpx; font-size: 20rpx; color: #ef4444; }
	.action-badge { font-size: 20rpx; padding: 4rpx 12rpx; border-radius: 14rpx; background: #f0edff; color: #6d5ef0; }
	.action-badge.act-SUCCESS { background: #e8f8ef; color: #10b981; }
	.action-badge.act-FAILED { background: #fef2f2; color: #ef4444; }
	.timeline { margin-top: 18rpx; border-top: 1rpx dashed #e5e7eb; padding-top: 14rpx; }
	.event { display: flex; padding: 6rpx 0; font-size: 21rpx; color: #6b7280; }
	.event-time { width: 170rpx; color: #9ca3af; flex: none; }
	.event-msg { flex: 1; }
	.collab-card { margin-top: 26rpx; background: #fff; border-radius: 28rpx; padding: 24rpx; border: 1rpx solid #ede9fe; }
	.collab-btn { margin-top: 16rpx; background: #6d5ef0; color: #fff; border-radius: 22rpx; font-size: 27rpx; font-weight: 700; }
	.collab-result { margin-top: 18rpx; background: #faf9ff; border-radius: 18rpx; padding: 18rpx; }
	.collab-plan { font-size: 21rpx; color: #7c3aed; background: #f3e8ff; border-radius: 12rpx; padding: 10rpx; margin-bottom: 12rpx; word-break: break-all; }
	.collab-agent { margin-top: 10rpx; padding-top: 10rpx; border-top: 1rpx solid #ede9fe; }
	.collab-role { font-size: 23rpx; font-weight: 700; color: #4c1d95; }
	.collab-answer { margin-top: 4rpx; font-size: 22rpx; color: #4b5563; line-height: 1.6; white-space: pre-wrap; }
	.collab-final { margin-top: 14rpx; padding-top: 12rpx; border-top: 1rpx dashed #c4b5fd; font-size: 23rpx; color: #111827; line-height: 1.6; white-space: pre-wrap; }
	.sched-create { display: flex; gap: 10rpx; align-items: center; }
	.sched-input { flex: 1; height: 68rpx; background: #f7f8fa; border-radius: 16rpx; padding: 0 16rpx; font-size: 23rpx; }
	.sched-time { width: 110rpx; height: 68rpx; background: #f7f8fa; border-radius: 16rpx; text-align: center; font-size: 23rpx; }
	.sched-btn { width: 120rpx; height: 68rpx; line-height: 68rpx; background: #f7b500; color: #1f2937; border-radius: 16rpx; font-size: 23rpx; font-weight: 700; padding: 0; }
	.sched-row { display: flex; align-items: center; padding: 14rpx 0; border-top: 1rpx solid #f1f2f4; }
	.sched-main { flex: 1; }
	.sched-title { font-size: 24rpx; color: #111827; font-weight: 600; }
	.sched-meta { margin-top: 4rpx; font-size: 20rpx; color: #9ca3af; }
	.sched-cancel { font-size: 21rpx; color: #ef4444; padding: 6rpx 12rpx; background: #fef2f2; border-radius: 14rpx; }
	.sched-done { font-size: 21rpx; color: #9ca3af; }
	.empty { text-align: center; color: #9ca3af; font-size: 24rpx; padding: 40rpx; }
</style>
