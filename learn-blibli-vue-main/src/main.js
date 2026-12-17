import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import './style.css'
import App from './App.vue'
import router from './router'
// 导入 Pinia，用于管理登录令牌等共享状态
import { createPinia } from 'pinia'

const app = createApp(App)
// 创建 Pinia 状态管理实例
const pinia = createPinia()

// 注册 Pinia，让组件和接口模块都能访问登录状态
app.use(pinia)


app.use(ElementPlus)
app.use(router)

app.mount('#app')