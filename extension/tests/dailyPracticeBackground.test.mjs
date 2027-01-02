import {test} from 'node:test'
import assert from 'node:assert/strict'
import {markDailyPracticed} from '../src/background/dailyPractice.ts'

function setupMockEnv() {
  const store = {
    'kk.extension.credential': {
      token: 'kk_ext_testtoken',
      username: 'tester',
      expiresAt: '2026-12-31T00:00:00Z',
      connectedAt: '2026-11-23T00:00:00Z',
    },
  }
  const requests = []

  globalThis.chrome = {
    storage: {
      local: {
        get: async (key) => {
          if (typeof key === 'string') {
            return key in store ? {[key]: store[key]} : {}
          }
          return {...store}
        },
        set: async (obj) => {
          Object.assign(store, obj)
        },
        remove: async (key) => {
          delete store[key]
        },
      },
    },
  }

  globalThis.fetch = async (url, init = {}) => {
    requests.push({url: String(url), init})
    if (String(url).endsWith('/api/practice/daily/mark-practiced')) {
      return {
        ok: true,
        status: 200,
        text: async () => JSON.stringify({practicedMemoryIds: [11, 22]}),
      }
    }
    return {ok: true, status: 200, text: async () => '{}'}
  }

  return {store, requests}
}

test('marks daily practiced memoryIds directly without session binding', async () => {
  const {requests} = setupMockEnv()

  const markRes = await markDailyPracticed('http://localhost:8080', {
    memoryIds: [11, 22],
  })

  assert.equal(markRes.ok, true)
  assert.deepEqual(markRes.practicedMemoryIds, [11, 22])
  assert.equal(requests.length, 1)
  assert.ok(requests[0].url.endsWith('/api/practice/daily/mark-practiced'))
  assert.deepEqual(JSON.parse(String(requests[0].init.body)), {
    memoryIds: [11, 22],
  })
})
