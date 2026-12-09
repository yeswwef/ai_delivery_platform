<script>
export default {
  onLaunch: function () {
  },
  onShow: function () {
  },
  onHide: function () {
  }
}
</script>

<style>
/* 全局隐藏滚动条（H5） */
/* #ifdef H5 */
::-webkit-scrollbar {
  width: 0 !important;
  height: 0 !important;
  display: none !important;
}
* {
  scrollbar-width: none !important;
  -ms-overflow-style: none !important;
}
uni-scroll-view .uni-scroll-view::-webkit-scrollbar,
uni-scroll-view .uni-scroll-view-content::-webkit-scrollbar {
  width: 0 !important;
  height: 0 !important;
  display: none !important;
}
/* #endif */

/*每个页面公共css */
/* #ifndef APP-PLUS-NVUE */
/* uni.css - 通用组件、模板样式库，可以当作一套ui库应用 */
/* 	    @import './common/uni.css'; */

/* H5 兼容 pc 所需 */
/* #ifdef H5 */
/* 桌面端：把 750rpx 的移动页面收成 480px 居中“手机壳”，避免横向拉伸 */
@media screen and (min-width: 481px) {
  html,
  body {
    background: #e9edf2;
    overflow-y: auto;
  }

  /* 桌面端只做 390px 手机壳，不强行做 PC 响应式 */
  #app,
  uni-app,
  .uni-app--maxwidth {
    width: 390px !important;
    min-height: 100vh;
    margin: 0 auto !important;
    display: block;
    background: #f5f6f8;
    box-shadow: 0 0 40px rgba(0, 0, 0, 0.08);
    position: relative;
  }

  .navBar {
    left: 50% !important;
    transform: translateX(-50%);
    width: 390px !important;
  }

  .navBar .person-box {
    left: calc(50% - 186px) !important;
  }

  .footer_order_buttom {
    left: 50% !important;
    transform: translateX(-50%);
    width: 360px !important;
  }

  /* 桌面 rpx 会偏大，压回头像/标题/菜单，避免标题换行和菜品溢出 */
  .restaurant_info {
    width: 350px !important;
  }

  .restaurant_info .right_title text {
    font-size: 22px !important;
    white-space: nowrap;
  }

  .restaurant_info .info_bottom .word {
    font-size: 12px !important;
    line-height: 18px !important;
  }

  .restaurant_menu_list .type_list {
    flex: 0 0 84px !important;
    width: 84px !important;
  }

  .restaurant_menu_list .vegetable_order_list {
    min-width: 0;
  }

  .restaurant_menu_list .dish_img {
    width: 90px !important;
    margin: 0 10px !important;
  }

  .restaurant_menu_list .dish_img_url {
    width: 90px !important;
    height: 90px !important;
  }

  .footer_order_buttom .order_but {
    background: #ffc200 !important;
    color: #333 !important;
    width: 100px !important;
  }
}

/* 顶栏通栏样式 */
/* .uni-top-window {
		    left: 0;
		    right: 0;
		} */

uni-page-body {
  background-color: #f5f5f5 !important;
  min-height: 100% !important;
  height: auto !important;
}

.uni-top-window uni-tabbar .uni-tabbar {
  background-color: #fff !important;
}

.uni-app--showleftwindow .hideOnPc {
  display: none !important;
}
/* #endif */

/* 以下样式用于 hello uni-app 演示所需 */
page {
  background-color: #efeff4;
  height: 100%;
  font-size: 28rpx;
  line-height: 1.8;
  /* overflow: hidden; */
}
.fix-pc-padding {
  padding: 0 100rpx;
}
.uni-header-logo {
  padding: 30rpx;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  margin-top: 10rpx;
}

.uni-header-image {
  width: 200rpx;
  height: 200rpx;
}

.uni-hello-text {
  color: #7a7e83;
}

.uni-hello-addfile {
  text-align: center;
  line-height: 300rpx;
  background: #fff;
  padding: 50rpx;
  margin-top: 20rpx;
  font-size: 38rpx;
  color: #808080;
}
/* #endif*/

/*checkbox 选项框大小  */
/* uni-checkbox .uni-checkbox-input {
		width: 30rpx !important;
		height: 30rpx !important; 
	} */
/*checkbox选中后样式  */
/* uni-checkbox .uni-checkbox-input.uni-checkbox-input-checked {
		background: #3D7EFF;
		border-color:#3D7EFF;
	} */
/*checkbox选中后图标样式  */
/* uni-checkbox .uni-checkbox-input.uni-checkbox-input-checked::before {
		width: 20rpx;
		height: 20rpx;  
		line-height: 20rpx;
		text-align: center;
		font-size: 18rpx;
		color: #fff;
		background: transparent;
		transform: translate(-70%, -50%) scale(1);
		-webkit-transform: translate(-70%, -50%) scale(1);
	} */
</style>
