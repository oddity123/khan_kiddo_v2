import {ElMessage} from 'element-plus'
import {createRouter, createWebHistory} from 'vue-router'

import {ADMIN_BASE_PATH} from '@/constants/admin'
import {SESSION_EXPIRED_MESSAGE} from '@/constants/auth'
import {useAuthStore} from '@/stores/auth'
import {applySeo} from '@/utils/seo'
import {rememberSignupFrom} from '@/utils/signupFrom'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/',
      name: 'home',
      component: () => import('@/views/HomeView.vue'),
      meta: {
        title: '首页',
        description:
          'Khan Kiddo 是 AI 口语英语学习助手：分析对话语法与表达，生成诊断报告，帮你更自然地说英语。',
      },
    },
      {
          path: '/login',
          name: 'login',
          component: () => import('@/views/LoginView.vue'),
          meta: {
            title: '登录',
            description: '登录 Khan Kiddo，开始口语对话分析与英语学习复盘。',
            guestOnly: true,
          },
      },
      {
          path: '/register',
          name: 'register',
          component: () => import('@/views/RegisterView.vue'),
          meta: {
            title: '注册',
            description: '注册 Khan Kiddo 账号，免费体验 AI 口语英语诊断与学习助手。',
            guestOnly: true,
          },
      },
      {
          path: '/conversation/analyze',
          name: 'conversation-analyze',
          component: () => import('@/views/conversation/AnalyzeView.vue'),
          meta: {
            title: '对话分析',
            robots: 'noindex, nofollow',
          },
      },
      {
          path: '/conversation/analyses/preview',
          name: 'conversation-analysis-preview',
          component: () => import('@/views/conversation/AnalysisDetailView.vue'),
          meta: {
            title: '分析预览',
            robots: 'noindex, nofollow',
            ephemeralAnalysis: true,
          },
      },
      {
          path: '/conversation/analyses',
          name: 'conversation-analyses',
          component: () => import('@/views/conversation/AnalysisListView.vue'),
          meta: {
            title: '分析历史',
            requiresAuth: true,
            robots: 'noindex, nofollow',
          },
      },
      {
          path: '/conversation/analyses/:id',
          name: 'conversation-analysis-detail',
          component: () => import('@/views/conversation/AnalysisDetailView.vue'),
          meta: {
            title: '分析详情',
            requiresAuth: true,
            robots: 'noindex, nofollow',
          },
      },
      {
          path: '/feedback',
          name: 'feedback',
          component: () => import('@/views/FeedbackView.vue'),
          meta: {
            title: '给我留言',
            description: '向 Khan Kiddo 团队留言反馈，分享使用体验与产品建议。',
          },
      },
      {
          path: '/privacy/extension',
          name: 'extension-privacy',
          component: () => import('@/views/ExtensionPrivacyView.vue'),
          meta: {
            title: '浏览器扩展隐私政策',
            description: 'Khan Kiddo Chrome 与 Edge 浏览器扩展的数据处理、权限、存储和用户选择说明。',
          },
      },
      {
          path: '/extension/connect',
          name: 'extension-connect',
          component: () => import('@/views/extension/ExtensionConnectView.vue'),
          meta: {
            title: '连接浏览器扩展',
            requiresAuth: true,
            robots: 'noindex, nofollow',
          },
      },

      {
          path: '/practice/voice',
          name: 'practice-voice',
          redirect: '/conversation/analyses',
          meta: {
            requiresAuth: true,
            robots: 'noindex, nofollow',
          },
      },
      {
          path: '/review',
          name: 'review-center',
          component: () => import('@/views/review/ReviewCenterView.vue'),
          meta: {
            title: '复盘中心',
            requiresAuth: true,
            robots: 'noindex, nofollow',
          },
      },
      {
          path: '/review/cards',
          name: 'review-cards',
          component: () => import('@/views/review/ReviewCardsView.vue'),
          meta: {
            title: '成长卡复习',
            requiresAuth: true,
            robots: 'noindex, nofollow',
          },
      },
      {
          path: '/reading',
          name: 'reading-library',
          component: () => import('@/views/reading/ReadingLibraryView.vue'),
          meta: {
            title: '英文阅读',
            requiresAuth: true,
            robots: 'noindex, nofollow',
          },
      },
      {
          path: '/reading/:bookId',
          name: 'reading-reader',
          component: () => import('@/views/reading/ReadingReaderView.vue'),
          meta: {
            title: '沉浸阅读',
            requiresAuth: true,
            immersive: true,
            robots: 'noindex, nofollow',
          },
      },
      {
          path: '/conversation/grammar-rag',
          name: 'conversation-grammar-rag',
          redirect: {path: '/review', query: {chat: '1'}},
      },
      {
          path: ADMIN_BASE_PATH,
          component: () => import('@/layouts/AdminLayout.vue'),
          meta: {
            requiresAuth: true,
            requiresAdmin: true,
            adminShell: true,
            robots: 'noindex, nofollow',
          },
          children: [
              {
                  path: '',
                  name: 'admin-home',
                  component: () => import('@/views/admin/AdminHomeView.vue'),
                  meta: {
                    title: '概览',
                  },
              },
              {
                  path: 'users',
                  name: 'admin-users',
                  component: () => import('@/views/admin/AdminUserListView.vue'),
                  meta: {
                    title: '用户管理',
                  },
              },
              {
                  path: 'analyses',
                  name: 'admin-analyses',
                  component: () => import('@/views/admin/AdminAnalysisListView.vue'),
                  meta: {
                    title: '对话管理',
                  },
              },
              {
                  path: 'knowledge/points',
                  name: 'admin-knowledge-points',
                  component: () => import('@/views/admin/AdminKnowledgeDictionaryView.vue'),
                  meta: {
                    title: '知识点字典',
                  },
              },
              {
                  path: 'users/:userId/analyses',
                  name: 'admin-user-analyses',
                  component: () => import('@/views/admin/AdminUserAnalysesView.vue'),
                  meta: {
                    title: '用户对话',
                  },
              },
              {
                  path: 'users/:userId/analyses/:id',
                  name: 'admin-analysis-detail',
                  component: () => import('@/views/conversation/AnalysisDetailView.vue'),
                  meta: {
                    title: '对话详情',
                    adminAnalysis: true,
                  },
              },
          ],
      },
  ],
})

router.beforeEach(async (to) => {
    const from = to.query.from
    rememberSignupFrom(Array.isArray(from) ? from[0] : from)
    const auth = useAuthStore()
    if (!auth.initialized) {
        await auth.initialize()
    }
    const expired = auth.expireIfNeeded()
    const requiresAuth = to.matched.some((record) => record.meta.requiresAuth)
    const requiresAdmin = to.matched.some((record) => record.meta.requiresAdmin)
    if (to.meta.guestOnly && auth.isAuthenticated) {
        return {path: '/'}
    }
    if (requiresAuth && !auth.isAuthenticated) {
        if (expired) {
            ElMessage.warning(SESSION_EXPIRED_MESSAGE)
        }
        return {path: '/login', query: {redirect: to.fullPath}}
    }
    if (requiresAdmin && !auth.isAdmin) {
        return {path: '/'}
    }
    return true
})

router.afterEach((to) => {
  applySeo({
    title: (to.meta.title as string) || 'Khan Kiddo',
    description: to.meta.description as string | undefined,
    path: to.path,
    robots: to.meta.robots as string | undefined,
  })
})

export default router
