import { cpSync, mkdirSync, existsSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const src = join(root, 'assets')
const dest = join(root, 'dist', 'assets')
if (!existsSync(src)) throw new Error(`missing ${src}`)
mkdirSync(dest, { recursive: true })
cpSync(src, dest, { recursive: true })
console.log('copied assets → dist/assets')
