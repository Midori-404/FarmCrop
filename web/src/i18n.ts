import fil from '../../i18n/fil.json'

export type Language = 'en' | 'fil'
const KEY = 'farmcrop_language'

export const language = (): Language => (localStorage.getItem(KEY) === 'fil' ? 'fil' : 'en')

export function setLanguage(l: Language) {
  localStorage.setItem(KEY, l)
  location.reload()
}

/** English text in, chosen language out. {0}, {1}… are filled with args. The phone uses the same fil.json. */
export function t(english: string, ...args: (string | number)[]) {
  const text = (language() === 'fil' && (fil as Record<string, string>)[english]) || english
  return text.replace(/\{(\d)\}/g, (mark, i) => String(args[Number(i)] ?? mark))
}

/** Flags are stored in English, joined with "; ". */
export const tFlags = (flags: string | null) => (flags ?? '').split('; ').map((f) => t(f)).join('; ')
