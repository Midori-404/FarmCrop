import { createClient } from '@supabase/supabase-js'

// Safe to publish: this key opens nothing by itself. The database rules in supabase/migrations decide.
export const supabase = createClient(
  'https://yqtpmpapifliurikfric.supabase.co',
  'sb_publishable_RPSK4xmKUathTZvnr4kcFA_QsymSSJp',
)
