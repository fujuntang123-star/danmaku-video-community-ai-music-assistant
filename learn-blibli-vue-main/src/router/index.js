import { createRouter, createWebHistory } from 'vue-router'
import Home from '../views/Home.vue'
import VideoDetail from '../views/VideoDetail.vue' // 详情页组件
import UserHome from '../views/UserHome.vue'
import SearchResult from '../views/SearchResult.vue'
import Anime from '../views/Anime.vue'
// 导入登录状态，供路由守卫判断
import { useTokenStore } from '../stores/token.js'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/',
      name: 'home',
      component: Home
    },
    {
      // :id 是动态参数，比如 /video/3 时 id 就是 3
      path: '/video/:id',
      name: 'video-detail',
      component: VideoDetail
    },
    {
      path: '/user',
      name: 'user-home',
      component: UserHome
    },
    {
      // 根据 URL 中的 keyword 查询参数展示视频搜索结果
      path: '/search',
      name: 'search',
      component: SearchResult
    },
    {
      path: '/anime',
      name: 'anime',
      component: Anime
    },
    {
      path: '/anime/episode/:id',
      name: 'anime-detail',
      component: () => import('../views/AnimeDetail.vue')
    },
    {
        // /user 用于查看 UP 主主页，/user-center 用于管理自己的资料
      path: '/user-center',
      name: 'user-center',

      // 懒加载：访问个人中心时才加载对应组件
      component: () => import('../components/user/UserCenter.vue'),

      // 声明该页面需要登录，下面的路由守卫会读取这个标记
      meta: { requiresAuth: true }
    },
    {
  path: '/music',
  name: 'music',
  component: () => import('../views/Music.vue')
},
    {
  // username 查询参数用于指定聊天对象
      path: '/chat',
      name: 'chat',
      component: () => import('../views/UserChat.vue'),

      // 使用已有路由守卫，要求用户先登录
      meta: { requiresAuth: true }
    },

  ]
})


// 每次切换页面前，检查目标页面是否要求登录
router.beforeEach((to) => {
  const tokenStore = useTokenStore()

  // 需要登录但没有令牌时，按照原项目的方式返回首页
  if (to.meta.requiresAuth && !tokenStore.token) {
    return '/'
  }

  // 不返回跳转地址时，路由正常继续
})

export default router