import { existsSync } from 'node:fs'
import { createInterface } from 'node:readline'
import { Writable } from 'node:stream'
import { Admins, type Role } from './admins.js'
import { openDatabase } from './database.js'

const HELP = `Usage: npm run admin -- <command>

  add <user name> [viewer]    Create an account. A viewer can look but not change anything.
  password <user name>        Set a new password and sign the account out everywhere.
  remove <user name>          Delete an account.
  list                        Show all accounts.
  backup <file>               Write a consistent copy of the database, also while the server runs.

Uses the database in the DATABASE environment variable.`

async function run([command, argument, role = 'admin']: string[]) {
  if (!command || !['add', 'password', 'remove', 'list', 'backup'].includes(command)) return console.log(HELP)
  if (command !== 'list' && !argument) throw new Error(HELP)
  if (!process.env.DATABASE) throw new Error('Set DATABASE to the path of the database file.')
  const db = openDatabase(process.env.DATABASE)
  const admins = new Admins(db)
  try {
    switch (command) {
      case 'add':
        if (role !== 'admin' && role !== 'viewer') throw new Error('The role is admin or viewer.')
        await admins.create(argument!, await askTwice(), role as Role)
        return console.log(`Created ${role} ${argument}.`)
      case 'password':
        if (!(await admins.setPassword(argument!, await askTwice()))) throw new Error(`There is no account ${argument}.`)
        return console.log(`Changed the password of ${argument}.`)
      case 'remove':
        if (!admins.remove(argument!)) throw new Error(`There is no account ${argument}.`)
        return console.log(`Removed ${argument}.`)
      case 'list':
        for (const admin of admins.list()) console.log(`${admin.username}\t${admin.role}`)
        return
      case 'backup':
        if (existsSync(argument!)) throw new Error(`${argument} already exists.`)
        db.prepare('VACUUM INTO ?').run(argument!)
        return console.log(`Wrote ${argument}.`)
    }
  } finally {
    db.close()
  }
}

/** Asks on the terminal without showing what is typed. Reads one line when the input is a pipe. */
async function askTwice(): Promise<string> {
  const isTerminal = process.stdin.isTTY
  const silent = new Writable({ write: (_chunk, _encoding, done) => done() })
  const lines = createInterface({ input: process.stdin, output: isTerminal ? silent : undefined, terminal: isTerminal })
  const input = lines[Symbol.asyncIterator]()
  const ask = async (question: string) => {
    if (isTerminal) process.stderr.write(question)
    const answer = await input.next()
    if (isTerminal) process.stderr.write('\n')
    return answer.done ? '' : answer.value
  }
  const password = await ask('Password (at least 12 characters): ')
  if (isTerminal && (await ask('The same again: ')) !== password) throw new Error('The passwords are different.')
  lines.close()
  return password
}

run(process.argv.slice(2)).catch((error: Error) => {
  console.error(error.message)
  process.exitCode = 1
})
