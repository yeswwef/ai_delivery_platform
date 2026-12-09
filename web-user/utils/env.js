// H5：走同源 /api，由 HBuilderX devServer 或 Nginx 反代到后端
// #ifdef H5
export const baseUrl = '/api'
export const fileBaseUrl = 'http://localhost:8080'
// #endif

// 小程序保持原课程隧道地址（真机调试用）
// #ifndef H5
export const baseUrl = 'http://2ae29966.r10.cpolar.top'
export const fileBaseUrl = 'http://2ae29966.r10.cpolar.top'
// #endif
