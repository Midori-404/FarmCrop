import { describe, expect, it } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import App from './App.tsx'
import { ADMIN_SECTIONS } from './pages/AdminPage.tsx'
import { FARM_ACTIONS } from './pages/FarmPage.tsx'

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  )
}

describe('FarmCrop website', () => {
  it('home page offers Admin and Farm', () => {
    renderAt('/')
    expect(screen.getByRole('link', { name: /admin/i })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /farm/i })).toBeInTheDocument()
  })

  it('clicking Admin opens the admin page with every section', async () => {
    renderAt('/')
    await userEvent.click(screen.getByRole('link', { name: /admin/i }))
    expect(screen.getByRole('heading', { level: 1, name: 'Admin' })).toBeInTheDocument()
    for (const s of ADMIN_SECTIONS) {
      expect(screen.getAllByText(s.name).length).toBeGreaterThan(0)
    }
  })

  it('clicking Farm opens the farm page with big buttons', async () => {
    renderAt('/')
    await userEvent.click(screen.getByRole('link', { name: /farm/i }))
    expect(screen.getByRole('heading', { level: 1, name: 'Farm' })).toBeInTheDocument()
    expect(screen.getAllByRole('button')).toHaveLength(FARM_ACTIONS.length)
  })

  it('unknown address falls back to the home page', () => {
    renderAt('/does-not-exist')
    expect(screen.getByRole('link', { name: /admin/i })).toBeInTheDocument()
  })
})
