<!--购买页-->
<template>
  <view class="customer-box">
    <view class="wrap">
      <view class="contion">
        <view class="orderPay">
          <view>
            <view v-if="timeout">订单已超时</view>
            <view v-else
              >支付剩余时间<text>{{ rocallTime || '15:00' }}</text></view
            >
          </view>
          <view class="money"
            >￥<text>{{ orderDataInfo.orderAmount }}</text></view
          >
          <view>{{ shopInfo.shopName || '真香外卖' }}-{{ orderDataInfo.orderNumber }}</view>
        </view>
      </view>
      <view class="box payBox">
        <view class="contion">
          <view class="example-body">
            <radio-group class="uni-list" @change="styleChange">
              <view class="uni-list-item">
                <view
                  class="uni-list-item__container"
                  v-for="(item, index) in payMethodList"
                  :key="item"
                >
                  <view class="uni-list-item__content">
                    <icon class="wechatIcon"></icon
                    ><text class="uni-list-item__content-title">{{
                      item
                    }}</text>
                  </view>
                  <view class="uni-list-item__extra">
                    <radio
                      :value="item"
                      color="#FFC200"
                      :checked="index == activeRadio"
                      class="radioIcon"
                    />
                  </view>
                </view>
              </view>
            </radio-group>
          </view>
        </view>
      </view>
      <view class="bottomBox btnBox">
        <button class="add_btn" type="primary" plain="true" @click="handleSave">
          确认支付
        </button>
      </view>
    </view>
  </view>
</template>

<script>
import { mapState } from "vuex";
import { paymentOrder, cancelOrder, getOrderDetail } from "@/pages/api/api.js";
export default {
  data() {
    return {
      timeout: false,
      rocallTime: "",
      orderId: null,
      orderDataInfo: {},
      activeRadio: 0,
      payMethodList: ["微信支付"],
      times: null,
    };
  },
  computed: {
    ...mapState(["orderData", "shopInfo"]),
  },
  onLoad(options) {
    this.orderId = options.orderId;
    this.loadOrderInfo();
  },
  methods: {
    // H5 刷新/直达支付页时 Vuex 可能为空，必须按 orderId 回查订单
    async loadOrderInfo() {
      let info = null;
      if (this.orderId) {
        try {
          const res = await getOrderDetail(this.orderId);
          if (res.code === 1 && res.data) info = res.data;
        } catch (e) {
          console.error("load order detail failed", e);
        }
      }
      if (!info) info = this.orderData || {};
      this.orderDataInfo = {
        ...info,
        orderNumber: info.number || info.orderNumber,
        orderAmount:
          info.amount !== undefined && info.amount !== null
            ? info.amount
            : info.orderAmount,
        orderTime: info.orderTime || "",
      };
      this.runTimeBack();
    },
    // 支付详情
    handleSave() {
      // 支付是最后一道登录门槛
      if (!uni.getStorageSync("token")) {
        uni.redirectTo({ url: "/pages/login/index" });
        return;
      }
      if (this.timeout) {
        cancelOrder(this.orderId).then((res) => {});
        uni.redirectTo({
          url: "/pages/details/index?orderId=" + this.orderId,
        });
      } else {
        // 如果支付成功进入成功页
        clearTimeout(this.times);
        const orderNumber =
          this.orderDataInfo.orderNumber || this.orderDataInfo.number;
        if (!orderNumber) {
          uni.showToast({ title: "订单号缺失，请返回重新下单", icon: "none" });
          return;
        }
        const params = {
          orderNumber,
          payMethod: this.activeRadio === 0 ? 1 : 2,
        };
        paymentOrder(params).then(async (res) => {
          if (res.code === 1) {
            // #ifdef H5
            // 后端 /user/order/payment 已经把订单置为已支付，H5 不再调用微信收银台
            await uni.showToast({ title: "模拟支付成功", icon: "success" });
            setTimeout(() => {
              uni.redirectTo({
                url: "/pages/success/index?orderId=" + this.orderId,
              });
            }, 800);
            return;
            // #endif
            const [err, payRes] = await uni.requestPayment({
              ...res.data,
              package: res.data.packageStr, // package 为微信支付必须的字段
            });
            console.log(err, payRes);
            if (err) {
              await uni.showToast({ title: "支付失败", icon: "error" });
              setTimeout(() => {
                // 下单失败!!
                uni.redirectTo({
                  url: "/pages/details/index?orderId=" + this.orderId,
                });
              }, 1500);
            } else {
              await uni.showToast({ title: "支付成功", icon: "success" });
              setTimeout(() => {
                // 下单成功!!
                uni.redirectTo({
                  url: "/pages/success/index?orderId=" + this.orderId,
                });
              }, 1500);
            }
          } else {
            uni.showToast({
              title: res.msg,
              duration: 1000,
              icon: "none",
            });
          }
        }).catch((err) => {
          uni.showToast({
            title: (err && err.msg) || "支付失败，请重试",
            duration: 1500,
            icon: "none",
          });
        });
      }
    },
    // // 订单倒计时
    runTimeBack() {
      const raw = this.orderDataInfo.orderTime;
      if (!raw) {
        this.rocallTime = '15:00';
        return;
      }
      const end = Date.parse(String(raw).replace(/-/g, "/"));
      const now = Date.parse(new Date());
      const m15 = 15 * 60 * 1000;
      const msec = m15 - (now - end);
      if (isNaN(msec)) {
        this.rocallTime = '15:00';
        return;
      }
      if (msec < 0) {
        this.timeout = true;
        clearTimeout(this.times);
      } else {
        let min = parseInt((msec / 1000 / 60) % 60);
        let sec = parseInt((msec / 1000) % 60);
        if (min < 10) {
          min = "0" + min;
        } else {
          min = min;
        }
        if (sec < 10) {
          sec = "0" + sec;
        } else {
          sec = sec;
        }
        this.rocallTime = min + ":" + sec;
        let that = this;
        if (min >= 0 && sec >= 0) {
          if (min === 0 && sec === 0) {
            this.timeout = true;
            clearTimeout(this.times);
            return;
          }
          this.times = setTimeout(function () {
            that.runTimeBack();
          }, 1000);
        }
      }
    },
  },
};
</script>
<style src="./../common/Navbar/navbar.scss" lang="scss" scoped></style>
<style src="./../order/style.scss" lang="scss"></style>
<style>
</style>
