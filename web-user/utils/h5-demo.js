// 仅用于 H5 演示：直接使用一个长期 JWT（userId=5），避免依赖微信登录。
// 生产环境应替换为手机号/账号登录，并由后端签发 token。
export const h5DemoToken =
  'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJ1c2VySWQiOjUsImV4cCI6MTc5OTEzMzU5N30.7Tm8Wz9Q4yX77soS9m1Kcf8GG94ntlFcJqr_edjjDf4'

export const h5DemoUser = {
  nickName: '真香用户',
  avatarUrl: '',
  phone: '13800000000',
}
