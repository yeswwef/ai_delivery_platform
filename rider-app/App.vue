<script>
export default {
  onLaunch: function () {},
  onShow: function () {},
  onHide: function () {}
}
</script>

<style>
page {
  background: #f5f6f8;
  color: #1f2430;
  font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", "Microsoft YaHei", sans-serif;
}
* { box-sizing: border-box; }
.rider-page {
  min-height: 100vh;
  background: #f5f6f8;
  padding-bottom: 150rpx;
}
.rider-page.no-tab { padding-bottom: 40rpx; }
.card {
  background: #ffffff;
  border-radius: 26rpx;
  padding: 26rpx 24rpx;
  margin: 0 24rpx 18rpx;
  box-shadow: 0 8rpx 26rpx rgba(20, 24, 36, 0.045);
}
.card-title { font-size: 32rpx; font-weight: 800; color: #1f2430; }
.sub-title { margin-top: 28rpx; }
.row { display: flex; align-items: center; }
.between { display: flex; align-items: center; justify-content: space-between; }
.flex1 { flex: 1; min-width: 0; }
.muted { color: #8b93a1; }
.small { font-size: 24rpx; }
.mt { margin-top: 18rpx; }
.price { color: #e5484d; font-weight: 800; }
.btn-primary {
  background: #ffc200; color: #1f2430; font-weight: 800;
  border-radius: 999rpx; height: 80rpx; line-height: 80rpx;
  text-align: center; font-size: 30rpx; border: none; padding: 0 30rpx;
}
.btn-dark {
  background: #1f2430; color: #ffffff; font-weight: 700;
  border-radius: 999rpx; height: 80rpx; line-height: 80rpx;
  text-align: center; font-size: 30rpx; border: none; padding: 0 30rpx;
}
.btn-plain {
  background: #ffffff; color: #1f2430; font-weight: 600;
  border-radius: 999rpx; height: 68rpx; line-height: 68rpx;
  text-align: center; font-size: 26rpx; border: 1rpx solid #e7e9ee; padding: 0 28rpx;
}
.btn-sm { height: 60rpx; line-height: 60rpx; padding: 0 28rpx; font-size: 26rpx; border-radius: 999rpx; }
button::after { border: none; }
.pill { display: inline-block; padding: 6rpx 16rpx; border-radius: 999rpx; font-size: 22rpx; }
.pill-green { background: #e7f7ee; color: #18a058; }
.pill-yellow { background: #fff4d1; color: #8a6a00; }
.pill-gray { background: #eef0f3; color: #6b7280; }
.pill-red { background: #ffecec; color: #e5484d; }
.pill-blue { background: #eaf2ff; color: #2563eb; }
.divider { height: 1rpx; background: #f0f1f4; margin: 20rpx 0; }
.page-head {
  background: linear-gradient(180deg, #ffd84d 0%, #ffc200 100%);
  padding: 30rpx 28rpx 38rpx;
  border-radius: 0 0 32rpx 32rpx;
}
.ph-title { font-size: 44rpx; font-weight: 900; color: #1f2430; letter-spacing: 1rpx; }
.ph-sub { font-size: 23rpx; color: #5b4b00; margin-top: 8rpx; }
.nav-head {
  background: linear-gradient(180deg, #ffd84d 0%, #ffc200 100%);
  padding: 28rpx 24rpx;
  border-radius: 0 0 30rpx 30rpx;
  display: flex; align-items: center; gap: 16rpx;
}
.nav-back {
  width: 60rpx; height: 60rpx; line-height: 54rpx; text-align: center;
  border-radius: 50%; background: rgba(255, 255, 255, 0.6);
  font-size: 44rpx; color: #1f2430; flex-shrink: 0;
}
.nav-title { font-size: 36rpx; font-weight: 900; flex: 1; color: #1f2430; }
.nav-sub { font-size: 22rpx; color: #5b4b00; }
.tabs { display: flex; gap: 16rpx; padding: 20rpx 24rpx 6rpx; }
.tab { padding: 14rpx 30rpx; border-radius: 999rpx; background: #ffffff; font-size: 26rpx; color: #6b7280; }
.tab.on { background: #1f2430; color: #ffc200; font-weight: 800; }
.empty { text-align: center; color: #9aa1ad; font-size: 26rpx; padding: 60rpx 0; }
input, textarea { font-family: inherit; }
@media screen and (min-width: 481px) {
  #app, uni-app { width: 100%; max-width: 390px; margin: 0 auto; background: #f5f6f8; }
  .rider-page { max-width: 390px; margin: 0 auto; }
  .tabbar { max-width: 390px; margin: 0 auto; }
}
</style>
