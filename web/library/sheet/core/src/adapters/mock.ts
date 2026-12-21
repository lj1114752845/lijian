import { getSqlDb } from '../script/sql'
import { logger } from '../utils/logger'

/**
 * Demo 辅助：向内部 sql.js 实例 seed 字典表（dict_catheter / dict_department），
 * 供 option_source_type = SQL 的选项脚本演示使用。
 * 宿主项目可自行通过 getSqlDb() 初始化自己的数据表。
 */

const DICT_CATHETER = [
  { code: 'CVC', name: '中心静脉导管', dept_code: 'ICU', sort_order: 10 },
  { code: 'PICC', name: '经外周中心静脉导管', dept_code: 'ICU', sort_order: 20 },
  { code: 'DC', name: '深静脉导管', dept_code: 'ICU', sort_order: 30 },
]

const DICT_DEPARTMENT = [
  { dept_code: 'ICU', dept_name: '重症医学科', parent_code: null, sort_order: 10 },
  { dept_code: 'ICU1', dept_name: '重症一区', parent_code: 'ICU', sort_order: 11 },
  { dept_code: 'ICU2', dept_name: '重症二区', parent_code: 'ICU', sort_order: 12 },
  { dept_code: 'W1', dept_name: '内科病房', parent_code: null, sort_order: 20 },
  { dept_code: 'W11', dept_name: '心内科', parent_code: 'W1', sort_order: 21 },
  { dept_code: 'W12', dept_name: '呼吸内科', parent_code: 'W1', sort_order: 22 },
]

let seeded = false

/** seed 演示字典表（幂等可重复调用：每次 DELETE 后重插，测试间可隔离） */
export async function seedDemoDictData(): Promise<void> {
  const db = await getSqlDb()
  db.run(
    'CREATE TABLE IF NOT EXISTS dict_catheter (code TEXT PRIMARY KEY, name TEXT, enabled INTEGER DEFAULT 1, dept_code TEXT, sort_order INTEGER)',
  )
  db.run(
    'CREATE TABLE IF NOT EXISTS dict_department (dept_code TEXT PRIMARY KEY, dept_name TEXT, parent_code TEXT, enabled INTEGER DEFAULT 1, sort_order INTEGER)',
  )
  db.run('DELETE FROM dict_catheter')
  for (const r of DICT_CATHETER) {
    db.run('INSERT INTO dict_catheter (code, name, enabled, dept_code, sort_order) VALUES (?, ?, 1, ?, ?)', [
      r.code,
      r.name,
      r.dept_code,
      r.sort_order,
    ])
  }
  db.run('DELETE FROM dict_department')
  for (const r of DICT_DEPARTMENT) {
    db.run(
      'INSERT INTO dict_department (dept_code, dept_name, parent_code, enabled, sort_order) VALUES (?, ?, ?, 1, ?)',
      [r.dept_code, r.dept_name, r.parent_code, r.sort_order],
    )
  }
  if (!seeded) {
    seeded = true
    logger.info('[demo] dict tables seeded')
  }
}
