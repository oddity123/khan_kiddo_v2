import {test} from 'node:test'
import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'
import {resolve} from 'node:path'

const extensionDir = resolve(import.meta.dirname, '..')

test('manifest declares both share and capture content scripts without duplicates', () => {
  const manifest = JSON.parse(readFileSync(resolve(extensionDir, 'manifest.json'), 'utf8'))
  const scripts = manifest.content_scripts
  assert.ok(Array.isArray(scripts))

  const shareEntries = scripts.filter((entry) => entry.js?.includes('chatgpt-share.js'))
  assert.equal(shareEntries.length, 1)
  assert.deepEqual(shareEntries[0].matches, [
    'https://chatgpt.com/share/*',
    'https://chat.openai.com/share/*',
  ])
  assert.equal(shareEntries[0].run_at, 'document_idle')

  const captureEntries = scripts.filter((entry) => entry.js?.includes('connection-capture.js'))
  assert.equal(captureEntries.length, 1)
  assert.deepEqual(captureEntries[0], {
    matches: ['https://chatgpt.com/*'],
    js: ['connection-capture.js'],
    run_at: 'document_start',
    world: 'MAIN',
  })
})

test('popup entry unconditionally mounts connection probe outside dev-only mode', () => {
  const mainTs = readFileSync(resolve(extensionDir, 'src/popup/main.ts'), 'utf8')
  assert.match(mainTs, /\bmountConnectionProbe\(\)/)
  assert.doesNotMatch(mainTs, /import\.meta\.env\.MODE\s*!==\s*['"]production['"]/)
})
