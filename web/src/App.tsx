import { Route, Routes } from 'react-router-dom'
import HomePage from './pages/HomePage.tsx'
import AdminPage from './pages/AdminPage.tsx'
import FarmPage from './pages/FarmPage.tsx'

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<HomePage />} />
      <Route path="/admin" element={<AdminPage />} />
      <Route path="/farm" element={<FarmPage />} />
      <Route path="*" element={<HomePage />} />
    </Routes>
  )
}
