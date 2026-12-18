<!-- 订单状态 -->
<template>
  <view>
    <view class="box">
      <view class="orderInfoTip">
        <view class="tit">{{ statusWord(orderDetailsData.status) }} <text class="smw"
            v-if="timeout && orderDetailsData.status === 1"> ( 已经超时)</text></view>
        <view class="rejectionReason" v-if="orderDetailsData.status === 7">
          <text v-if="orderDetailsData.payStatus === 1 || orderDetailsData.payStatus === 2">退款成功</text>
          <text v-else-if="orderDetailsData.cancelReason">{{ orderDetailsData.cancelReason }}</text>
          <text v-else-if="orderDetailsData.rejectionReason">{{ orderDetailsData.rejectionReason }}</text>
        </view>
        <view v-if="!timeout && orderDetailsData.status === 1">
          <view class="time">
            <view class="timeIcon"></view>
            等待支付：
            <text>{{ rocallTime }}</text>
            <text>{{ paymentTime }}</text>
          </view>
        </view>
        <view class="refundStatus" v-if="refundInfo">
          <text class="refundLabel">退款申请：</text>
          <text class="refundText">{{ refundText }}</text>
          <text v-if="refundInfo.status === 'REJECTED'" class="refundHint">（可重新申请）</text>
        </view>
        <view class="againBtn">
          <button class="new_btn" type="default" @click="handleCancel('center', orderDetailsData)"
            v-if="!timeout && orderDetailsData.status === 1">
            取消订单
          </button>
          <button class="new_btn" type="default" @click="handleCancel('center', orderDetailsData)"
            v-if="orderDetailsData.status === 2">
            取消订单
          </button>
          <button class="new_btn btn" type="default" @click="handlePay(orderDetailsData.id)"
            v-if="!timeout && orderDetailsData.status === 1">
            立即支付
          </button>
          <button class="new_btn" type="default" @click="handleRefund('center')"
            v-if="[3, 4].includes(orderDetailsData.status) && (!refundInfo || refundInfo.status === 'REJECTED')">
            申请退款
          </button>
          <button class="new_btn btn" type="default" @click="goReview"
            v-if="orderDetailsData.status === 5">
            评价
          </button>
          <button class="new_btn" type="default" @click="oneMoreOrder(orderDetailsData.id)"
            v-if="orderDetailsData.status !== 7 && orderDetailsData.status !== 2">
            再来一单
          </button>
        </view>
      </view>
    </view>
    <view class="box timeTip" v-if="!timeout && orderDetailsData.status === 1">
      <view class="icon newIcon"></view>
      请在15分钟内完成支付，超时将自动取消。
    </view>
    <view class="box timeTip" v-if="orderDetailsData.status === 6 && orderDetailsData.payStatus === 2">
      <view class="icon moneyIcon"></view>
      您的订单已
      <text>退款成功</text>
      。
    </view>
  </view>
</template>
<script>
import { statusWord } from "@/utils/index";
import { repetitionOrder, delShoppingCart } from "../../api/api";
export default {
  // 获取父级传的数据
  props: {
    // 订单详情
    orderDetailsData: {
      type: Object,
      default: () => ({}),
    },
    // 倒计时间
    timeout: {
      type: Boolean,
      default: false,
    },
    // 支付时间
    rocallTime: {
      type: String,
      default: "",
    },
    refundInfo: {
      type: Object,
      default: null,
    },
  },
  computed: {
    refundText() {
      const s = this.refundInfo && this.refundInfo.status
      if (s === 'PENDING') return '审核中，未取餐时商家超时 10 分钟自动通过；已取餐需商家人工处理'
      if (s === 'APPROVED') return '已退款'
      if (s === 'REJECTED') return this.refundInfo.remark ? '已驳回：' + this.refundInfo.remark : '已驳回'
      return s || ''
    },
  },
  methods: {
    // 地址选择
    statusWord(status) {
      this.$emit("statusWord", status);
      // return errr;
      return statusWord(status);
    },
    //取消订单
    handleCancel(type, obj) {
      this.$emit("handleCancel", { type: type, obj: obj });
    },
    // 立即支付
    handlePay(id) {
      this.$emit("handlePay", id);
    },
    // 催单
    handleReminder(type, id) {
      this.$emit("handleReminder", { type: type, id: id });
    },
    // 申请退款
    handleRefund(type) {
      this.$emit("handleRefund", type);
    },
    goReview() {
      uni.navigateTo({ url: "/pages/review/index?orderId=" + this.orderDetailsData.id });
    },
    // 再来一单
    async oneMoreOrder(id) {
      try {
        await delShoppingCart();
      } catch (e) {
        console.warn("clean cart before reorder failed", e);
      }
      try {
        const res = await repetitionOrder(id);
        if (res.code === 1) {
          uni.reLaunch({ url: "/pages/index/index" });
        } else {
          uni.showToast({ title: res.msg || "再来一单失败", icon: "none" });
        }
      } catch (e) {
        const msg = (e && (e.msg || (e.data && e.data.msg))) || "再来一单失败，请稍后重试";
        uni.showToast({ title: msg, icon: "none" });
      }
    },
  },
};
</script>
<style src="../../order/style.scss" lang="scss"></style>
<style scoped>
.refundStatus {
  margin: 10rpx 0 6rpx;
  padding: 14rpx 20rpx;
  background: #fff7e6;
  border-radius: 8rpx;
  font-size: 24rpx;
  color: #8a5a00;
}
.refundLabel { color: #6b7280; }
.refundText { font-weight: 600; }
.refundHint { color: #6b7280; margin-left: 8rpx; }
</style>