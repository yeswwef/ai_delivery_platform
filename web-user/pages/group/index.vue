<template>
	<view class="group-page">
		<view class="ghead">
			<view class="ghead-row">
				<text class="gback" @click="goBack">‹</text>
				<text class="gtitle">团购</text>
				<text class="gsub">附近好价 · 到店外送都能用</text>
			</view>
			<view class="gsearch">
				<text class="gsearch-ico">⌕</text>
				<input class="gsearch-input" v-model="keyword" placeholder="搜索团购套餐、商家" />
			</view>
		</view>

		<view class="gtabs">
			<view v-for="t in tabs" :key="t.key" class="gtab" :class="{ on: tab === t.key }" @click="tab = t.key">{{ t.label }}</view>
		</view>

		<view class="gbody">
			<view v-if="loading" class="gempty">加载中...</view>
			<view v-else-if="filtered.length === 0" class="gempty">暂时没有团购套餐</view>

			<view v-for="item in filtered" :key="item.id" class="gcard" @click="openDetail(item)">
				<image v-if="item.image" class="gimg" :src="item.image" mode="aspectFill" />
				<view v-else class="gimg gimg-fallback">🍲</view>
				<view class="ginfo">
					<view class="gtag-row">
						<text class="gtag">{{ typeName(item) }}</text>
						<text class="gtag light">{{ item.categoryName || '团购套餐' }}</text>
					</view>
					<text class="gname">{{ item.name }}</text>
					<text class="gdesc">{{ item.description || '到店核销，随时可退' }}</text>
					<view class="gprice-row">
						<text class="gprice">¥{{ money(item.price) }}</text>
						<text class="gorigin">¥{{ money(item.originalPrice) }}</text>
						<text class="gsold">已售 {{ item.sold || 0 }}</text>
					</view>
					<view class="gbuy">抢购</view>
				</view>
			</view>

			<view class="voucher-box">
				<view class="voucher-head">
					<text class="voucher-title">我的团购券</text>
					<text class="voucher-count">{{ vouchers.length }} 张</text>
					<text class="voucher-verify" @click.stop="goVerify">商家核销 →</text>
				</view>
				<view v-if="vouchers.length === 0" class="voucher-empty">下单后团购券会出现在这里</view>
				<scroll-view v-else scroll-x class="voucher-scroll">
					<view v-for="v in vouchers" :key="v.id" class="voucher-card" :class="{ used: v.status !== 'UNUSED' }" @click.stop="openVoucher(v)">
						<view class="voucher-left">
							<text class="voucher-name">{{ v.setmealName }}</text>
							<text class="voucher-code">{{ v.code }}</text>
							<text class="voucher-valid">有效期至 {{ (v.validEnd || '').slice(0, 10) }}</text>
						</view>
						<view class="voucher-right">
							<text class="voucher-status">{{ v.status === 'UNUSED' ? '待使用' : '已核销' }}</text>
							<text class="voucher-qr-hint">出示二维码</text>
						</view>
					</view>
				</scroll-view>
			</view>

			<view class="gnote">团购券支持到店核销；未使用可在有效期内申请退款（演示环境为模拟支付）。</view>
		</view>

		<!-- 详情弹层 -->
		<view v-if="detail" class="mask" @click="closeDetail">
			<view class="sheet" @click.stop>
				<view class="sheet-close" @click="closeDetail">×</view>
				<image v-if="detail.image" class="sheet-img" :src="detail.image" mode="aspectFill" />
				<view v-else class="sheet-img sheet-fallback">🍲</view>
				<text class="sheet-name">{{ detail.name }}</text>
				<text class="sheet-desc">{{ detail.description }}</text>
				<view class="sheet-tags">
					<text class="gtag">{{ typeName(detail) }}</text>
					<text class="gtag light">有效期 {{ detail.validDays || 30 }} 天</text>
					<text class="gtag light">库存 {{ detail.stock || 0 }}</text>
				</view>
				<view v-if="detail.dishes && detail.dishes.length" class="dishes">
					<text class="dishes-title">套餐内容</text>
					<view v-for="d in detail.dishes" :key="d.id || d.dishId" class="dish-line">
						<text>{{ d.name || d.dishName }}</text>
						<text>×{{ d.quantity || 1 }}</text>
					</view>
				</view>
				<view class="sheet-bottom">
					<view class="qty">
						<text class="qty-btn" @click="dec">−</text>
						<text class="qty-num">{{ qty }}</text>
						<text class="qty-btn" @click="inc">+</text>
					</view>
					<view class="sheet-pay" @click="submit">
						<text class="sheet-price">¥{{ money(detail.price * qty) }}</text>
						<text class="sheet-submit">{{ submitting ? '提交中...' : '提交订单' }}</text>
					</view>
				</view>
			</view>
		</view>

		<!-- 券码弹层 -->
		<view v-if="currentVoucher" class="mask" @click="currentVoucher = null">
			<view class="vsheet" @click.stop>
				<view class="vsheet-close" @click="currentVoucher = null">×</view>
				<text class="vsheet-title">团购券</text>
				<text class="vsheet-name">{{ currentVoucher.setmealName }}</text>
				<image v-if="currentVoucher.qrCode" class="qr" :src="currentVoucher.qrCode" mode="aspectFit" />
				<text class="vcode">{{ currentVoucher.code }}</text>
				<text class="vvalid">有效期 {{ (currentVoucher.validStart || '').slice(0,10) }} 至 {{ (currentVoucher.validEnd || '').slice(0,10) }}</text>
				<text class="vstatus">{{ currentVoucher.status === 'UNUSED' ? '待核销' : '已核销' }}</text>
				<view class="vbtn" @click="currentVoucher = null">知道了</view>
			</view>
		</view>
	</view>
</template>

<script>
	import { groupSetmealPage, groupSetmealDetail, createGroupOrder, payGroupOrder, groupVoucherByOrder, myVouchers } from '../api/api.js'
	
	export default {
		data() {
			return {
				keyword: '',
				tab: 'all',
				tabs: [
					{ key: 'all', label: '全部' },
					{ key: 'takeout', label: '外卖套餐' },
					{ key: 'dine', label: '到店套餐' },
					{ key: 'coupon', label: '代金券' }
				],
				items: [],
				vouchers: [],
				loading: false,
				detail: null,
				qty: 1,
				submitting: false,
				currentVoucher: null
			}
		},
		computed: {
			filtered() {
				return this.items.filter(i => {
					const kw = this.keyword.trim()
					if (kw && !(i.name || '').includes(kw)) return false
					if (this.tab === 'all') return true
					return this.typeOf(i) === this.tab
				})
			}
		},
		onShow() {
			if (!this.$store.state.token) {
				uni.reLaunch({ url: '/pages/login/index' })
				return
			}
			this.loadList()
			this.loadVouchers()
		},
		methods: {
			money(v) {
				return Number(v || 0).toFixed(2)
			},
			goBack() {
				const pages = getCurrentPages()
				if (pages.length > 1) uni.navigateBack()
				else uni.reLaunch({ url: '/pages/home/index' })
			},
			typeOf(item) {
				const n = item.name || ''
				if (n.includes('甜品') || n.includes('饮品') || n.includes('代金')) return 'coupon'
				if (n.includes('轻食') || n.includes('四人') || n.includes('聚餐')) return 'dine'
				return 'takeout'
			},
			typeName(item) {
				const t = this.typeOf(item)
				return t === 'dine' ? '到店套餐' : t === 'coupon' ? '代金券' : '外卖套餐'
			},
			async loadList() {
				this.loading = true
				try {
					const res = await groupSetmealPage({ page: 1, pageSize: 20 })
					this.items = (res.data && res.data.records) || []
				} catch (e) {
					uni.showToast({ title: (e && e.msg) || '团购加载失败', icon: 'none' })
				} finally {
					this.loading = false
				}
			},
			async loadVouchers() {
				try {
					const res = await myVouchers()
					this.vouchers = res.data || []
				} catch (e) {}
			},
			async openDetail(item) {
				this.qty = 1
				this.detail = item
				try {
					const res = await groupSetmealDetail(item.id)
					if (res.data) this.detail = res.data
				} catch (e) {}
			},
			closeDetail() {
				if (this.submitting) return
				this.detail = null
			},
			inc() {
				if (this.detail && this.qty < (this.detail.stock || 99)) this.qty++
			},
			dec() {
				if (this.qty > 1) this.qty--
			},
			async submit() {
				if (!this.detail || this.submitting) return
				this.submitting = true
				try {
					const created = await createGroupOrder({ setmealId: this.detail.id, quantity: this.qty })
					const order = created.data || {}
					await payGroupOrder(order.number)
					const vres = await groupVoucherByOrder(order.id)
					this.currentVoucher = vres.data || null
					this.detail = null
					uni.showToast({ title: '支付成功，已发券', icon: 'none' })
					this.loadVouchers()
					this.loadList()
				} catch (e) {
					uni.showToast({ title: (e && e.msg) || '下单失败', icon: 'none' })
				} finally {
					this.submitting = false
				}
			},
			openVoucher(v) {
				this.currentVoucher = v
			},
			goVerify() {
				// #ifdef H5
				window.open('/static/verify.html')
				// #endif
				// #ifndef H5
				uni.showToast({ title: '请在商家端核销', icon: 'none' })
				// #endif
			}
		}
	}
</script>

<style scoped>
	.group-page { min-height: 100vh; background: #f5f6f8; }
	.ghead { background: linear-gradient(135deg, #ffe066, #ffc200); padding: 18px 16px 14px; }
	.ghead-row { display: flex; align-items: baseline; gap: 10px; }
	.gback { font-size: 26px; color: #222; margin-right: 4px; line-height: 1; }
	.gtitle { font-size: 24px; font-weight: 900; color: #222; }
	.gsub { font-size: 11px; color: #6b5b1e; }
	.gsearch { margin-top: 12px; height: 38px; background: #fff; border-radius: 19px; display: flex; align-items: center; padding: 0 14px; }
	.gsearch-ico { font-size: 18px; color: #999; margin-right: 8px; }
	.gsearch-input { flex: 1; font-size: 13px; color: #333; }
	.gtabs { display: flex; background: #fff; padding: 8px 12px; gap: 8px; position: sticky; top: 0; z-index: 5; }
	.gtab { padding: 6px 12px; border-radius: 14px; font-size: 12px; color: #555; background: #f3f4f6; }
	.gtab.on { background: #222; color: #fff; font-weight: 600; }
	.gbody { padding: 10px 12px 30px; }
	.gempty { text-align: center; color: #999; font-size: 12px; padding: 40px 0; }
	.gcard { background: #fff; border-radius: 14px; padding: 12px; display: flex; gap: 12px; margin-bottom: 10px; box-shadow: 0 2px 10px rgba(0,0,0,.04); }
	.gimg { width: 100px; height: 100px; border-radius: 12px; flex: 0 0 auto; background: #fff7e0; }
	.gimg-fallback { display: flex; align-items: center; justify-content: center; font-size: 38px; }
	.ginfo { flex: 1; min-width: 0; position: relative; }
	.gtag-row { display: flex; gap: 6px; flex-wrap: wrap; }
	.gtag { font-size: 10px; color: #ff7a00; background: #fff3e0; padding: 2px 6px; border-radius: 4px; }
	.gtag.light { color: #8b8f99; background: #f3f4f6; }
	.gname { display: block; font-size: 16px; font-weight: 700; color: #222; margin-top: 6px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
	.gdesc { display: block; font-size: 11px; color: #9aa0aa; margin-top: 4px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
	.gprice-row { display: flex; align-items: baseline; gap: 6px; margin-top: 10px; }
	.gprice { color: #ff4d2d; font-size: 20px; font-weight: 800; }
	.gorigin { color: #b9bdc6; font-size: 11px; text-decoration: line-through; }
	.gsold { color: #b9bdc6; font-size: 10px; margin-left: auto; }
	.gbuy { position: absolute; right: 0; bottom: 0; background: #ffc200; color: #222; font-size: 12px; font-weight: 700; padding: 6px 12px; border-radius: 14px; }
	.voucher-box { margin-top: 16px; background: #1f2430; border-radius: 16px; padding: 14px; }
	.voucher-head { display: flex; align-items: center; gap: 8px; }
	.voucher-title { color: #fff; font-size: 15px; font-weight: 700; }
	.voucher-count { color: #ffc200; font-size: 11px; }
	.voucher-verify { margin-left: auto; color: #ffc200; font-size: 11px; }
	.voucher-empty { color: #8b91a0; font-size: 11px; padding: 18px 0 4px; }
	.voucher-scroll { white-space: nowrap; margin-top: 10px; }
	.voucher-card { display: inline-flex; width: 250px; background: #2b3140; border-radius: 12px; padding: 10px; margin-right: 10px; vertical-align: top; }
	.voucher-card.used { opacity: .55; }
	.voucher-left { flex: 1; min-width: 0; }
	.voucher-name { display: block; color: #fff; font-size: 12px; font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
	.voucher-code { display: block; color: #ffc200; font-size: 11px; margin-top: 8px; letter-spacing: 1px; }
	.voucher-valid { display: block; color: #8b91a0; font-size: 9px; margin-top: 6px; }
	.voucher-right { width: 62px; display: flex; flex-direction: column; align-items: flex-end; justify-content: space-between; }
	.voucher-status { color: #6ee7a8; font-size: 10px; }
	.voucher-qr-hint { color: #8b91a0; font-size: 9px; }
	.gnote { color: #9aa0aa; font-size: 10px; line-height: 1.6; margin-top: 14px; padding: 0 4px; }
	.mask { position: fixed; inset: 0; background: rgba(0,0,0,.55); z-index: 99; display: flex; align-items: flex-end; justify-content: center; }
	.sheet { width: 100%; max-width: 480px; background: #fff; border-radius: 20px 20px 0 0; padding: 18px 18px 24px; position: relative; max-height: 86vh; overflow-y: auto; }
	.sheet-close { position: absolute; right: 14px; top: 10px; font-size: 24px; color: #999; }
	.sheet-img { width: 100%; height: 170px; border-radius: 14px; background: #fff7e0; }
	.sheet-fallback { display: flex; align-items: center; justify-content: center; font-size: 64px; }
	.sheet-name { display: block; font-size: 20px; font-weight: 800; margin-top: 12px; }
	.sheet-desc { display: block; color: #8b8f99; font-size: 12px; line-height: 1.6; margin-top: 6px; }
	.sheet-tags { display: flex; gap: 6px; flex-wrap: wrap; margin-top: 10px; }
	.dishes { margin-top: 14px; border-top: 1px dashed #eee; padding-top: 12px; }
	.dishes-title { font-size: 13px; font-weight: 700; color: #333; }
	.dish-line { display: flex; justify-content: space-between; font-size: 12px; color: #666; padding: 6px 0; }
	.sheet-bottom { display: flex; align-items: center; gap: 12px; margin-top: 18px; }
	.qty { display: flex; align-items: center; gap: 10px; }
	.qty-btn { width: 30px; height: 30px; border-radius: 50%; background: #f3f4f6; text-align: center; line-height: 30px; font-size: 18px; color: #333; }
	.qty-num { min-width: 18px; text-align: center; font-size: 15px; font-weight: 700; }
	.sheet-pay { flex: 1; height: 46px; background: #ffc200; border-radius: 23px; display: flex; align-items: center; justify-content: center; gap: 10px; }
	.sheet-price { font-size: 16px; font-weight: 800; color: #222; }
	.sheet-submit { font-size: 14px; font-weight: 700; color: #222; }
	.vsheet { width: 300px; background: #fff; border-radius: 18px; padding: 20px; text-align: center; position: relative; }
	.vsheet-close { position: absolute; right: 12px; top: 8px; font-size: 22px; color: #999; }
	.vsheet-title { display: block; color: #999; font-size: 12px; }
	.vsheet-name { display: block; font-size: 17px; font-weight: 800; margin-top: 6px; }
	.qr { width: 190px; height: 190px; margin-top: 12px; }
	.vcode { display: block; font-size: 18px; font-weight: 800; letter-spacing: 2px; color: #222; margin-top: 6px; }
	.vvalid { display: block; color: #8b8f99; font-size: 10px; margin-top: 6px; }
	.vstatus { display: inline-block; margin-top: 10px; color: #16a34a; background: #e8f9ef; border-radius: 10px; padding: 3px 10px; font-size: 11px; }
	.vbtn { margin-top: 14px; height: 40px; line-height: 40px; background: #ffc200; border-radius: 20px; font-weight: 700; font-size: 13px; }
</style>
