<template>
  <view class="tabbar">
    <view class="tabbar-item" :class="{ active: active === 'workbench' }" @click="go('/pages/workbench/index')">
      <image class="ico" src="/static/home/icons/line-home.png" mode="aspectFit"></image>
      <text>工作台</text>
    </view>
    <view class="tabbar-item" :class="{ active: active === 'hall' }" @click="go('/pages/hall/index')">
      <image class="ico" src="/static/home/icons/line-group.png" mode="aspectFit"></image>
      <text>抢单</text>
    </view>
    <view class="tabbar-item" :class="{ active: active === 'tasks' }" @click="go('/pages/my-tasks/index')">
      <image class="ico" src="/static/home/icons/line-review.png" mode="aspectFit"></image>
      <text>任务</text>
    </view>
    <view class="tabbar-item" :class="{ active: active === 'profile' }" @click="go('/pages/profile/index')">
      <image class="ico" src="/static/home/icons/line-my.png" mode="aspectFit"></image>
      <text>我的</text>
    </view>
  </view>
</template>

<script>
export default {
  props: { active: { type: String, default: '' } },
  methods: {
    go(url) {
      uni.reLaunch({ url })
    }
  }
}
</script>

<style scoped>
.tabbar {
  position: fixed; left: 0; right: 0; bottom: 0; z-index: 99;
  height: 118rpx; padding: 8rpx 12rpx calc(8rpx + env(safe-area-inset-bottom));
  background: #ffffff; display: flex; align-items: flex-end; justify-content: space-around;
  box-shadow: 0 -6rpx 24rpx rgba(31, 36, 48, 0.06);
}
.tabbar-item {
  flex: 1; height: 100rpx; display: flex; flex-direction: column;
  align-items: center; justify-content: center; color: #8a909c; font-size: 20rpx;
}
.tabbar-item .ico { width: 42rpx; height: 42rpx; margin-bottom: 4rpx; opacity: .38; }
.tabbar-item.active .ico { opacity: 1; }
.tabbar-item.active { color: #1f2430; font-weight: 700; }
</style>
