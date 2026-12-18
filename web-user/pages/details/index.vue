<template>
  <view>
    <!-- 导航 -->
    <uni-nav-bar @clickLeft="goBack" left-icon="back" leftIcon="arrowleft" title="订单详情" statusBar="true" fixed="true"
      color="#ffffff" backgroundColor="#333333"></uni-nav-bar>
    <!-- end -->
    <view class="order_content orderDetail">
      <view class="order_content_box" scroll-y="true" scroll-top="0rpx">
        <!-- 支付状态 -->
        <status ref="status" :timeout="timeout" :orderDetailsData="orderDetailsData" :rocallTime="rocallTime" :refundInfo="refundInfo"
          @statusWord="statusWord" @paymentTime="paymentTime" @handlePay="handlePay" @handleReminder="handleReminder"
          @handleRefund="handleRefund" @handleCancel="handleCancel" @one-more-order="oneMoreOrder"></status>
        <!-- end -->
        <!-- 订单详情 -->
        <order-detail :orderDataes="orderDataes" :orderDetailsData="orderDetailsData"
          :showDisplay="showDisplay"></order-detail>
        <!-- end -->
        <!-- 联系商家 -->
        <view class="box contactMerchant">
          <button @click="handlePhone('bottom', orderDetailsData.shopTelephone)">
            <view class="phoneIcon"></view>
            联系商家
          </button>
          <!-- 骑手接单后显示联系骑手 -->
          <button class="call-rider" v-if="deliveryProgress && deliveryProgress.riderPhone"
            @click="handlePhone('bottom', deliveryProgress.riderPhone)">
            <view class="phoneIcon"></view>
            联系骑手
          </button>
        </view>
        <!-- end -->
        <!-- 配送信息 -->
        <delivery-info :orderDetailsData="orderDetailsData"></delivery-info>
        <!-- end -->
        <!-- 配送进度（骑手接单后实时进度） -->
        <view class="box riderProgress" v-if="deliveryProgress && deliveryProgress.status">
          <view class="rpTitle">配送进度</view>
          <view class="rpStatus">
            {{ deliveryProgress.statusText }}
            <text v-if="deliveryProgress.etaMinutes"> · 预计 {{ deliveryProgress.etaMinutes }} 分钟送达</text>
          </view>
          <view class="rpRow" v-if="deliveryProgress.riderName">骑手：{{ deliveryProgress.riderName }} {{ deliveryProgress.riderPhone }}</view>
          <view class="rpRow" v-if="deliveryProgress.pickupAddress">取餐点：{{ deliveryProgress.pickupAddress }}</view>
          <view class="rpRow" v-if="deliveryProgress.dropAddress">送达地址：{{ deliveryProgress.dropAddress }}</view>
          <view class="rpRow" v-if="deliveryProgress.riderLat">骑手位置：{{ deliveryProgress.riderLat }}, {{ deliveryProgress.riderLng }}（{{ deliveryProgress.riderLocationAt }}）</view>
        </view>
        <!-- end -->
        <!-- 订单信息 -->
        <order-info :orderDetailsData="orderDetailsData"></order-info>
        <!-- end -->
      </view>
      <!-- 联系商家弹层 -->
      <uni-popup ref="commonPopup" class="comPopupBox">
        <view class="popup-content">
          <view class="text">{{ textTip }}</view>
          <view class="btn" v-if="showConfirm">
            <view @click="closePopupInfo">确认</view>
          </view>
          <view class="btn" v-else>
            <view @click="closePopupInfo">先等等</view>
            <view @click="handlePhone('bottom')">拨打电话</view>
          </view>
        </view>
      </uni-popup>
      <!-- 拨打电话弹层 -->
      <view class="container phoneCon">
        <uni-popup ref="phone" @change="change" class="popupBox">
          <view class="popup-content">
            <view>{{ phone }}</view>
            <view @click="call">呼叫</view>
            <view @click="closePopup" class="closePopup">取消</view>
          </view>
        </uni-popup>
      </view>
      <!-- end -->
    </view>
  </view>
</template>
<script src="../../utils/common.js"></script>
<script src="./index.js"></script>
<style src="./../common/Navbar/navbar.scss" lang="scss" scoped></style>
<style src="../order/style.scss" lang="scss"></style>

<style scoped>
.riderProgress {
  padding: 24rpx 30rpx;
  border-top: 1rpx solid #f2f2f2;
}
.rpTitle { font-size: 30rpx; font-weight: 700; color: #333; margin-bottom: 12rpx; }
.rpStatus { font-size: 28rpx; color: #ffc200; font-weight: 700; margin-bottom: 10rpx; }
.rpRow { font-size: 26rpx; color: #666; line-height: 1.7; }
</style>
