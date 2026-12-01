import { useEffect, useState } from 'react'
import { ArrowDownLeft } from 'lucide-react'
import { Sidebar } from './components/Sidebar'
import { TemplatesPage } from './components/TemplatesPage'
import { CarriersPage } from './components/CarriersPage'
import { ProcessedBlsPage } from './components/ProcessedBlsPage'
import { api, errorText } from './api'
import type { Carrier, Template, View } from './types'

const viewTitles: Record<View, [string, string]> = {
  processed: ['Trabajo', 'BL procesados'],
  templates: ['Configuración', 'Plantillas'],
  carriers: ['Configuración', 'Navieras'],
}

function App() {
  const [view, setView] = useState<View>('templates')
  const [templates, setTemplates] = useState<Template[]>([])
  const [carriers, setCarriers] = useState<Carrier[]>([])
  const [selectedId, setSelectedId] = useState('')
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState('')

  async function reloadTemplates() {
    const loaded = await api.listTemplates()
    setTemplates(loaded)
    setSelectedId((current) =>
      loaded.some((template) => template.id === current)
        ? current
        : (loaded[0]?.id ?? ''),
    )
  }

  async function reloadCarriers() {
    setCarriers(await api.listCarriers())
  }

  async function loadConfiguration() {
    setLoading(true)
    setLoadError('')
    try {
      await Promise.all([reloadTemplates(), reloadCarriers()])
    } catch (exception) {
      setLoadError(errorText(exception))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    void loadConfiguration()
  }, [])

  function openTemplate(id: string) {
    setSelectedId(id)
    setView('templates')
  }

  const [area, title] = viewTitles[view]

  function renderView() {
    if (view === 'processed') {
      return <ProcessedBlsPage />
    }
    if (loading) {
      return <p className="muted">Cargando configuración…</p>
    }
    if (loadError) {
      return (
        <div className="load-error">
          <p className="error-message">{loadError}</p>
          <button
            className="button button-secondary"
            onClick={() => void loadConfiguration()}
          >
            Reintentar
          </button>
        </div>
      )
    }
    if (view === 'templates') {
      return (
        <TemplatesPage
          templates={templates}
          onReload={reloadTemplates}
          carriers={carriers}
          selectedId={selectedId}
          onSelect={setSelectedId}
          onManageCarriers={() => setView('carriers')}
        />
      )
    }
    return (
      <CarriersPage
        templates={templates}
        carriers={carriers}
        onReload={reloadCarriers}
        onOpenTemplate={openTemplate}
        onBack={() => setView('templates')}
      />
    )
  }

  return (
    <div className="app-shell">
      <Sidebar view={view} onNavigate={setView} />
      <main className="main">
        <header className="topbar">
          <div className="breadcrumb">
            <span>{area}</span>
            <span className="breadcrumb-divider">/</span>
            <strong>{title}</strong>
          </div>
          <div className="topbar-right">
            <span className="demo-pill">
              <span className="demo-dot" /> Empresa demo
            </span>
            <span className="avatar" aria-label="Empresa demo">
              E
            </span>
          </div>
        </header>
        <div className="content">
          {renderView()}
          {view !== 'processed' && (
            <div className="page-note">
              <ArrowDownLeft size={15} />
              <span>
                Revisá tus instrucciones antes de comenzar a validar documentos.
              </span>
            </div>
          )}
        </div>
      </main>
    </div>
  )
}

export default App
