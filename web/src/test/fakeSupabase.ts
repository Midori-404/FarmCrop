import type { PGlite } from '@electric-sql/pglite'

// The small part of supabase-js that the pages use, answered by the real SQL files in PGlite.
type Result = { data: unknown; error: { message: string } | null }
type Json = Record<string, unknown>
const q = (name: string) => `"${name.replace(/"/g, '""')}"`

export function fakeSupabase(db: PGlite, login: { role: 'owner' | 'farm' }) {
  async function run(sql: string, params: unknown[]): Promise<Result> {
    try {
      return await db.transaction(async (tx) => {
        await tx.exec(`set local role authenticated; set local request.jwt.claims = '{"app_metadata":{"role":"${login.role}"}}'`)
        const r = await tx.query<{ data: unknown }>(sql, params)
        return { data: r.rows[0]?.data ?? null, error: null }
      })
    } catch (e) {
      return { data: null, error: { message: (e as Error).message } }
    }
  }

  class Query implements PromiseLike<Result> {
    private where: string[] = []
    private params: unknown[] = []
    private tail = ''
    private order_: string[] = []
    private build: (where: string) => string
    private table: string
    constructor(table: string) {
      this.table = table
      this.build = (where) => `select coalesce(json_agg(r), '[]') as data from (select * from ${q(table)}${where}) r`
    }
    private param(v: unknown) { return `$${this.params.push(v)}` }
    private filter(c: string, op: string, v: unknown) { this.where.push(`${q(c)} ${op} ${this.param(v)}`); return this }
    select() { return this }
    eq(c: string, v: unknown) { return this.filter(c, '=', v) }
    neq(c: string, v: unknown) { return this.filter(c, '<>', v) }
    gte(c: string, v: unknown) { return this.filter(c, '>=', v) }
    lte(c: string, v: unknown) { return this.filter(c, '<=', v) }
    in(c: string, v: string[]) { this.where.push(`${q(c)}::text = any(${this.param(v)})`); return this }
    order(c: string, o?: { ascending?: boolean }) { this.order_.push(q(c) + (o?.ascending === false ? ' desc' : '')); return this }
    limit(n: number) { this.tail = ` limit ${n}`; return this }
    private write(row: Json, conflict: string) {
      const cols = Object.keys(row).map(q).join(', ')
      const p = this.param(JSON.stringify(row))
      this.build = () => `insert into ${q(this.table)} (${cols}) select ${cols} from json_populate_record(null::${q(this.table)}, ${p}::json) ${conflict}`
      return this
    }
    insert(row: Json) { return this.write(row, '') }
    upsert(row: Json) {
      const key = this.table === 'worker_pay' ? 'worker_id' : 'id'
      return this.write(row, `on conflict (${key}) do update set ${Object.keys(row).map((c) => `${q(c)} = excluded.${q(c)}`).join(', ')}`)
    }
    update(row: Json) {
      const p = this.param(JSON.stringify(row))
      const set = Object.keys(row).map((c) => `${q(c)} = (select n.${q(c)} from json_populate_record(null::${q(this.table)}, ${p}::json) n)`)
      this.build = (where) => `update ${q(this.table)} set ${set.join(', ')}${where}`
      return this
    }
    delete() { this.build = (where) => `delete from ${q(this.table)}${where}`; return this }
    then<A, B>(done?: ((r: Result) => A | PromiseLike<A>) | null, failed?: ((e: unknown) => B | PromiseLike<B>) | null) {
      const where = (this.where.length ? ` where ${this.where.join(' and ')}` : '') + (this.order_.length ? ` order by ${this.order_.join(', ')}` : '') + this.tail
      return run(this.build(where), this.params).then(done, failed)
    }
  }

  return {
    from: (table: string) => new Query(table),
    async rpc(name: string, args: Json = {}): Promise<Result> {
      const isSet = (await db.query<{ proretset: boolean }>('select proretset from pg_proc where proname = $1', [name])).rows[0].proretset
      const list = Object.keys(args).map((a, i) => `${q(a)} => $${i + 1}`).join(', ')
      return run(isSet ? `select coalesce(json_agg(r), '[]') as data from ${q(name)}(${list}) r` : `select to_json(${q(name)}(${list})) as data`, Object.values(args))
    },
    storage: { from: () => ({
      createSignedUrl: async (path: string): Promise<Result> => ({ data: { signedUrl: `https://photos.test/${path}` }, error: null }),
      upload: async (): Promise<Result> => ({ data: {}, error: null }),
    }) },
  }
}
