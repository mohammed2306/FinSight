import test from 'node:test'
import assert from 'node:assert/strict'
import {filterCompanies} from './src/filter.js'

const rows = [{name:'TEST Company', symbol:'ABC', industry:'TEST'}]
test('case insensitive name and symbol', () => {
  assert.deepEqual(filterCompanies(rows,' ab '),rows)
  assert.deepEqual(filterCompanies(rows,'company'),rows)
})
test('industry and text filters combine', () => {
  assert.deepEqual(filterCompanies(rows,'abc','other'),[])
  assert.deepEqual(filterCompanies(rows,'','TEST'),rows)
})
