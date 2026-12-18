<!--历史订单-->
<template>
  <view class="history_order">
    <uni-nav-bar @clickLeft="goBack" left-icon="back" leftIcon="arrowleft" title="历史订单" statusBar="true" fixed="true"
      color="#ffffff" backgroundColor="#333333"></uni-nav-bar>
    <!-- 根据scrollinto和:id="'tab'+index"切换下方轮播 -->
    <scroll-view scroll-x class="scroll-row" :scroll-into-view="scrollinto" :scroll-with-animation="true" enable-flex>
      <view v-for="(item, index) in tabBars" :key="index" :id="'tab' + index" class="scroll-row-item"
        @click="changeTab(index)">
        <view :class="tabIndex == index ? 'scroll-row-item-act' : ''"><text class="line"></text>{{ item }}</view>
      </view>
    </scroll-view>
    <view class="store-scope">
      <view class="scope-item" :class="{ on: scope === 'current' }" @click="setScope('current')">当前门店</view>
      <view class="scope-item" :class="{ on: scope === 'all' }" @click="setScope('all')">全部门店</view>
    </view>
    <!--  滑块内容 对应的是顶部选项卡的切换 :current="tabIndex"  设置的是y方向上可以滚动-->
    <swiper :current="tabIndex" @change="onChangeSwiperTab" :style="{ height: scrollH + 'px' }">
      <swiper-item v-for="(item, index) in tabBars" :key="index">
        <!-- 垂直滚动区域  scroll和swiper的高度都要给且是一样的高度-->
        <scroll-view scroll-y="true" :style="{ height: scrollH + 'px' }" @scrolltolower="lower">
          <!-- 可垂直滚动区域 显示真正内容-->
          <view class="main recent_orders" v-if="recentOrdersList && recentOrdersList.length > 0">
            <!-- 历史订单列表 -->
            <view class="box order_lists" v-for="(item, index) in recentOrdersList" :key="index" :class="{
              'item-last': Number(index) + 1 === recentOrdersList.length,
            }">
              <!-- 时间和支付状态 -->
              <view class="date_type">
                <!-- 时间 -->
                <text class="time">{{ item.orderTime }}</text>
                <!-- 支付状态 -->
                <text class="type status" :class="{ status: item.status == 2 }">{{
                  statusWord(item.status)
                }}</text>
              </view>
              <!-- 门店 -->
              <view class="store-name" v-if="item.storeName">🏪 {{ item.storeName }}</view>
              <!-- 点菜的内容 -->
              <view class="orderBox" @click="goDetail(item.id)">
                <view class="food_num">
                  <scroll-view scroll-x="true" class="pic" style="width: 100%; overflow: hidden; white-space: nowrap">
                    <view class="food_num_item" v-for="(num, y) in item.orderDetailList" :key="y">
                      <view class="img">
                        <image :src="num.image"></image>
                      </view>
                      <view class="food">{{ num.name }}</view>
                    </view>
                  </scroll-view>
                </view>
                <!-- 商品数量及金额 -->
                <view class="numAndAum">
                  <view><text>￥{{ item.amount.toFixed(2) }}</text></view>
                  <view><text>共{{ numes(item.orderDetailList).count }}件</text></view>
                </view>
              </view>
              <view class="againBtn">
                <button class="new_btn btn" type="default" @click="goReview(item.id)"
                  v-if="item.status === 5">
                  评价
                </button>
                <button class="new_btn" type="default" @click="oneMoreOrder(item.id)">
                  再来一单
                </button>
                <button class="new_btn btn" type="default" @click="goDetail(item.id)"
                  v-if="item.status === 1 && getOvertime(item.orderTime) > 0">
                  去支付
                </button>
                <button class="new_btn btn" type="default" @click="handleReminder('center', item.id)"
                  v-if="item.status === 2">
                  催单
                </button>
              </view>
            </view>
          </view>
        </scroll-view>
      </swiper-item>
    </swiper>
    <uni-popup ref="commonPopup" class="comPopupBox">
      <view class="popup-content">
        <view class="text">{{ textTip }}</view>
        <view class="btn" v-if="showConfirm">
          <view @click="closePopup">确认</view>
        </view>
      </view>
    </uni-popup>
  </view>
</template>

<script>
import {
  getOrderPage,
  repetitionOrder,
  reminderOrder,
  delShoppingCart,
  queryOrdersCheckStatus
} from "../api/api.js";
import { mapMutations } from "vuex";
import Empty from "@/components/empty/empty";
import { statusWord, getOvertime } from "@/utils/index.js";
export default {
  components: {
    Empty,
  },
  data() {
    return {
      recentOrdersList: [],
      pageInfo: {
        page: 1,
        pageSize: 10,
        total: 0,
      },
      status: "",
      payStatus: "",
      loadingType: 0,
      showTitle: false,
      scrollinto: "tab0",
      scrollH: 0,
      tabIndex: 0,
      scope: 'current',
      tabBars: ["全部订单", "待付款", "待收货", "待评价", "退款"],
      // 状态对应的接口和参数
      urlMap: {
        0: { fn: getOrderPage, key: "status" },
        1: { fn: getOrderPage, key: "status" },
        2: { fn: getOrderPage, key: "status" },
        3: { fn: getOrderPage, key: "status" },
        4: { fn: getOrderPage, key: "status" },
      },
      textTip: "",
      showConfirm: false,
      isEmpty: false,
    };
  },
  onLoad(options) {
    const q = options && options.status;
    this.scope = options && options.scope === 'all' ? 'all' : 'current';
    if (q === 'unpaid') {
      this.tabIndex = 1; this.status = 1; this.payStatus = 0; this.scrollinto = 'tab1';
    } else if (q === 'received') {
      this.tabIndex = 2; this.status = 3; this.scrollinto = 'tab2';
    } else if (q === 'comment') {
      this.tabIndex = 3; this.status = 5; this.scrollinto = 'tab3';
    } else if (q === 'refund') {
      this.tabIndex = 4; this.status = 6; this.scrollinto = 'tab4';
    }
    this.getList();
  },
  onShow() {
    // 从订单详情返回或停留时自动刷新，骑手送达/退款审核后状态自动同步
    if (this.recentOrdersList.length > 0 && this.pageInfo.page === 1) {
      this.refreshCurrentList();
    }
    this.startAutoRefresh();
  },
  onHide() {
    this.stopAutoRefresh();
  },
  onUnload() {
    this.showTitle = false;
    this.stopAutoRefresh();
  },
  onReady() {
    uni.getSystemInfo({
      success: (res) => {
        this.scrollH = res.windowHeight - uni.upx2px(160);
      },
    });
  },
  onPullDownRefresh() {
    this.pageInfo.page = 1;
    this.loadingType = 0;
    this.recentOrdersList = [];
    this.finished = false;
    this.getList();
    uni.stopPullDownRefresh();
    this.showTitle = true;
  },
  onReachBottom() {
    if (this.recentOrdersList.length < Number(this.pageInfo.total)) {
      this.pageInfo.page++;
      this.loadingStatus = "loading";
      this.getList(this.status);
      this.showTitle = true;
    }
  },
  methods: {
    ...mapMutations(["setAddressBackUrl"]),
    numes(list) {
      let count = 0;
      let total = 0;
      list.length > 0 &&
        list.forEach((obj) => {
          count += Number(obj.number);
          total += Number(obj.number) * Number(obj.amount);
        });
      return { count: count, total: total };
    },
    statusWord(status) {
      return statusWord(status);
    },
    getOvertime(time) {
      return getOvertime(time);
    },
    setScope(scope) {
      if (this.scope === scope) return;
      this.scope = scope;
      this.pageInfo.page = 1;
      this.recentOrdersList = [];
      this.getList();
    },
    startAutoRefresh() {
      this.stopAutoRefresh();
      this.refreshTimer = setInterval(() => {
        this.refreshCurrentList();
      }, 4000);
    },
    stopAutoRefresh() {
      if (this.refreshTimer) {
        clearInterval(this.refreshTimer);
        this.refreshTimer = null;
      }
    },
    // 自动刷新当前列表（仅第一页，不弹 loading，避免打扰浏览和破坏分页）
    refreshCurrentList() {
      if (this.pageInfo.page !== 1) return;
      const key = this.urlMap[this.tabIndex].key;
      const fn = this.urlMap[this.tabIndex].fn;
      const params = {
        pageSize: 10,
        page: 1,
      };
      if (this.scope === 'current') {
        params.storeId = uni.getStorageSync('currentStoreId') || '';
      }
      params[key] = this[key];
      this.quietSeq = (this.quietSeq || 0) + 1;
      const seq = this.quietSeq;
      fn(params)
        .then((res) => {
          if (seq !== this.quietSeq) return;
          if (res.code === 1) {
            const records = (res.data && res.data.records) || [];
            this.recentOrdersList = records;
            this.pageInfo.total = res.data.total;
            this.isEmpty = true;
          }
        })
        .catch(() => {});
    },
    // 获取历史订单列表
    getList() {
      const key = this.urlMap[this.tabIndex].key;
      const fn = this.urlMap[this.tabIndex].fn;
      const page = this.pageInfo.page;
      const params = {
        pageSize: 10,
        page: page
      };
      if (this.scope === 'current') {
        params.storeId = uni.getStorageSync('currentStoreId') || ''
      }
      params[key] = this[key]
      // 防止快速切 tab 时旧请求覆盖新请求
      this.reqSeq = (this.reqSeq || 0) + 1;
      const seq = this.reqSeq;
      uni.showLoading({ title: "加载中", mask: true });
      fn(params).then((res) => {
        if (seq !== this.reqSeq) return;
        if (res.code === 1) {
          setTimeout(() => {
            if (seq === this.reqSeq) uni.hideLoading();
          }, 100);
          const records = (res.data && res.data.records) || [];
          this.recentOrdersList = page === 1 ? records : this.recentOrdersList.concat(records);
          this.pageInfo.total = res.data.total;
          this.isEmpty = true;
        }
      });
    },
    goReview(id) {
      uni.navigateTo({ url: '/pages/review/index?orderId=' + id });
    },
    // 再来一单
    async oneMoreOrder(id) {
      // 清空购物车失败不应该阻断“再来一单”
      try {
        await delShoppingCart();
      } catch (e) {
        console.warn("clean cart before reorder failed", e);
      }
      try {
        const res = await repetitionOrder(id);
        if (res.code === 1) {
          // 无论从账号页还是历史页进入，都直接回选餐页
          uni.reLaunch({ url: "/pages/index/index" });
        } else {
          uni.showToast({ title: res.msg || "再来一单失败", icon: "none" });
        }
      } catch (e) {
        const msg = (e && (e.msg || (e.data && e.data.msg))) || "再来一单失败，请稍后重试";
        uni.showToast({ title: msg, icon: "none" });
      }
    },
    // tab 切换：用 query 重新进入，彻底避免并发请求串数据
    changeTab(index) {
      if (this.tabIndex === index) return;
      const qs = ['all', 'unpaid', 'received', 'comment', 'refund'][index];
      uni.redirectTo({ url: '/pages/historyOrder/historyOrder?status=' + qs + '&scope=' + this.scope });
    },
    onChangeSwiperTab(e) {
      // swiper 只负责视觉，不在这里发请求，避免和 query 重复加载
      this.tabIndex = e.detail.current;
      this.scrollinto = 'tab' + e.detail.current;
    },
    dataAdd() {
      const pages = Math.ceil(this.pageInfo.total / 10); //计算总页数
      if (this.pageInfo.page === pages) {
        this.loadingText = "没有更多了";
        this.loading = true;
      } else {
        this.pageInfo.page++;
        this.getList();
      }
    },

    lower() {
      this.loadingText = "数据加载中...";
      this.loading = true;
      this.dataAdd();
    },
    // 去详情页面
    goDetail(id) {
      this.setAddressBackUrl("/pages/historyOrder/historyOrder");
      uni.navigateTo({ url: "/pages/details/index?orderId=" + id });
    },
    // 催单
    handleReminder(type, id) {
      reminderOrder(id).then((res) => {
        if (res.code === 1) {
          this.showConfirm = true;
          this.textTip = "您的催单信息已发出！";
          this.$refs.commonPopup.open(type);
          this.getList(this.status);
        }
      });
    },
    // 关闭弹层
    closePopup(type) {
      this.$refs.commonPopup.close(type);
    },
    // 返回我的
    goBack() {
      uni.redirectTo({
        url: "/pages/account/index",
      });
    },
  },
};
</script>

<style lang="scss" scoped>
.history_order {
  height: 100%;

  .recent_orders {
    padding-top: 8rpx;
  }
}

.scroll-row {
  height: 88rpx;
  line-height: 88rpx;
  background-color: #fff;
  padding: 0 30rpx;
  box-shadow: 0 2px 4px 0 rgba(0, 0, 0, 0.06);
  width: 100vw;
  box-sizing: border-box;
  flex-wrap: nowrap;
  overflow: auto;
  display: flex;
}

.store-scope {
  display: flex;
  gap: 16rpx;
  padding: 16rpx 30rpx;
  background: #fff;
  border-top: 1rpx solid #f2f2f2;
}
.scope-item {
  padding: 10rpx 26rpx;
  border-radius: 999rpx;
  background: #f5f5f5;
  color: #666;
  font-size: 24rpx;
}
.scope-item.on {
  background: #f5a623;
  color: #1f2937;
  font-weight: 600;
}

.scroll-row-item {
  margin-right: 88rpx;
  color: #666;
  display: inline-block;
  font-size: 28rpx;
  flex-shrink: 0;
}

.scroll-row-item-act {
  color: #333;
  position: relative;
  font-weight: 600;

  .line {
    width: 32rpx;
    height: 8rpx;
    display: block;
    background: #ffc200;
    border-radius: 8rpx;
    transform: translate(-50%, -50%);
    position: absolute;
    bottom: -4rpx;
    left: 50%;
  }
}

.store-name {
  margin: 12rpx 0 4rpx;
  font-size: 24rpx;
  color: #8a6d3b;
  font-weight: 600;
}
</style>
