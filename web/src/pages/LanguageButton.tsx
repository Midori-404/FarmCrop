import { language, setLanguage } from '../i18n.ts'

export default function LanguageButton() {
  const filipino = language() === 'fil'
  return (
    <button className="log-out" lang={filipino ? 'en' : 'fil'} onClick={() => setLanguage(filipino ? 'en' : 'fil')}>
      {filipino ? 'English' : 'Filipino'}
    </button>
  )
}
