



















































import { Component, Vue, Watch } from 'vue-property-decorator'
import { Route } from 'vue-router'
import { Form as ElForm, Input } from 'element-ui'
import { UserModule } from '@/store/modules/user'
import { isValidUsername } from '@/utils/validate'

@Component({
  name: 'Login',
})
export default class extends Vue {
  private validateUsername = (rule: any, value: string, callback: Function) => {
    if (!value) {
      callback(new Error('请输入用户名'))
    } else {
      callback()
    }
  }
  private validatePassword = (rule: any, value: string, callback: Function) => {
    if (value.length < 6) {
      callback(new Error('密码必须在6位以上'))
    } else {
      callback()
    }
  }
  private loginForm = {
    username: 'admin',
    password: '123456',
  } as {
    username: String
    password: String
  }

  loginRules = {
    username: [{ validator: this.validateUsername, trigger: 'blur' }],
    password: [{ validator: this.validatePassword, trigger: 'blur' }],
  }
  private loading = false
  private redirect?: string
  private loginMode: 'merchant' | 'platform' = 'merchant'

  private setLoginMode(mode: 'merchant' | 'platform') {
    this.loginMode = mode
  }

  @Watch('$route', { immediate: true })
  private onRouteChange(route: Route) {}

  // 登录
  private handleLogin() {
    ;(this.$refs.loginForm as ElForm).validate(async (valid: boolean) => {
      if (valid) {
        this.loading = true
        await UserModule.Login(this.loginForm as any)
          .then((res: any) => {
            if (String(res.code) === '1') {
              const roleCode = res.data && res.data.roleCode
              if (this.loginMode === 'platform' && roleCode !== 'PLATFORM_ADMIN') {
                this.loading = false
                this.$message.error('该账号不是平台管理员，请切换到“商户端”登录')
                return
              }
              if (this.loginMode === 'merchant' && roleCode === 'PLATFORM_ADMIN') {
                this.loading = false
                this.$message.error('平台管理员请切换到“平台管理端”登录')
                return
              }
              if (this.loginMode === 'platform') {
                window.location.href = '/platform/'
              } else {
                this.$router.push('/')
              }
            } else {
              // this.$message.error(res.msg)
              this.loading = false
            }
          })
          .catch(() => {
            // this.$message.error('用户名或密码错误！')
            this.loading = false
          })
      } else {
        return false
      }
    })
  }
}
