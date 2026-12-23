import { supabase } from '../supabase.ts'

export default function LogOutButton() {
  // 'local': logs out this browser only, not the phones that share the login.
  return (
    <button className="log-out" onClick={() => supabase.auth.signOut({ scope: 'local' })}>
      Log out
    </button>
  )
}
