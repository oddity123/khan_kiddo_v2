import assert from 'node:assert/strict'
import {test} from 'node:test'

import {
  applyCollectedMarksToHtml,
  classifySelectionMode,
  cleanSelectedText,
  computePopoverPosition,
  extractContextSentence,
} from './readingSelection.ts'

test('classifySelectionMode separates single English word from multi-word phrase or sentence', () => {
  assert.equal(classifySelectionMode('curiosity'), 'word')
  assert.equal(classifySelectionMode('  well-chosen, '), 'word')
  assert.equal(classifySelectionMode("don't"), 'word')
  assert.equal(classifySelectionMode('take a toll on'), 'sentence')
  assert.equal(classifySelectionMode('The rain fell quietly.'), 'sentence')
  assert.equal(classifySelectionMode('   ...   '), null)
  assert.equal(classifySelectionMode('中文标点'), null)
})

test('cleanSelectedText strips wrapping punctuation cleanly', () => {
  assert.equal(cleanSelectedText(' “quietly.” '), 'quietly')
  assert.equal(cleanSelectedText('“take a toll on”'), 'take a toll on')
})

test('extractContextSentence isolates containing sentence without breaking on abbreviations', () => {
  const paragraph =
    'Dr. Smith paused by the door. He noticed the pewter sheen before dusk. Then he walked away.'
  assert.equal(
    extractContextSentence(paragraph, 'pewter'),
    'He noticed the pewter sheen before dusk.',
  )
  assert.equal(
    extractContextSentence(paragraph, 'Dr. Smith'),
    'Dr. Smith paused by the door.',
  )
})

test('computePopoverPosition keeps floating box inside viewport and flips when top is tight', () => {
  const nearTop = computePopoverPosition(
    {left: 10, top: 20, right: 90, bottom: 44, width: 80, height: 24},
    {width: 200, height: 80},
    {width: 800, height: 600},
  )
  assert.equal(nearTop.placement, 'bottom')
  assert.ok(nearTop.left >= 14)
  assert.ok(nearTop.top >= 44)

  const middle = computePopoverPosition(
    {left: 360, top: 300, right: 440, bottom: 324, width: 80, height: 24},
    {width: 200, height: 80},
    {width: 800, height: 600},
  )
  assert.equal(middle.placement, 'top')

  // 底部/中部选区 + 高内容弹窗（height=500, viewport=720）：绝不超出视口底边
  const tallNearBottom = computePopoverPosition(
    {left: 300, top: 460, right: 420, bottom: 484, width: 120, height: 24},
    {width: 410, height: 500},
    {width: 1200, height: 720},
  )
  assert.ok(tallNearBottom.top >= 16)
  assert.ok(tallNearBottom.top + Math.min(500, tallNearBottom.maxHeight) <= 720 - 16)
})

test('applyCollectedMarksToHtml highlights collected terms without corrupting HTML tags', () => {
  const html = '<p class="lead">Quiet <em>curiosity</em> opens new doors.</p>'
  const marked = applyCollectedMarksToHtml(html, ['curiosity', 'opens new doors'])
  assert.ok(marked.includes('<p class="lead">'))
  assert.ok(marked.includes('<mark class="kk-read-mark">curiosity</mark>'))
  assert.ok(marked.includes('<mark class="kk-read-mark">opens new doors</mark>'))
})
