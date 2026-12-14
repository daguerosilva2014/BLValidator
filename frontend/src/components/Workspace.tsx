import { useEffect, useState } from 'react'
import { ArrowDownLeft, LogOut } from 'lucide-react'
import { Sidebar } from './Sidebar'
import { TemplatesPage } from './TemplatesPage'
import { CarriersPage } from './CarriersPage'
import { ProcessedBlsPage } from './ProcessedBlsPage'
import { UsersPage } from './UsersPage'
import { MailboxesPage } from './MailboxesPage'
import { AuditPage } from './AuditPage'
import { api, errorText } from '../api'
import type { Account, Carrier, Template, View } from '../types'

const viewTitles: Record<View, [string, string]> = {
  processed: ['Trabajo', 'BL procesados'],
  templates: ['Configuración', 'Plantillas'],
  carriers: ['Configuración', 'Navieras'],
  mailboxes: ['Configuración', 'Casillas'],
  users: ['Administración', 'Usuarios'],
  audit: ['Administración', 'Auditoría'],
}

type Props = {
  account: Account
  onSignOut: () => void
  onSignOutEverywhere: () => Promise<void>
}

export function Workspace({ account, onSignOut, onSignOutEverywhere }: Props) {
  const [view, setView] = useState<View>('templates')
  const [templates, setTemplates] = useState<Template[]>([])
  const [carriers, setCarriers] = useState<Carrier[]>([])
  const [selectedId, setSelectedId] = useState('')
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState('')
  const isAdmin = account.role === 'ADMIN'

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
    if (view === 'users' && isAdmin) {
      return <UsersPage currentUserId={account.userId} />
    }
    if (view === 'mailboxes' && isAdmin) {
      return <MailboxesPage />
    }
    if (view === 'audit' && isAdmin) {
      return <AuditPage />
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
    if (view === 'carriers') {
      return (
        <CarriersPage
          templates={templates}
          carriers={carriers}
          onReload={reloadCarriers}
          onOpenTemplate={openTemplate}
          onBack={() => setView('templates')}
          canManage={isAdmin}
        />
      )
    }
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
    <div className="app-shell">
      <Sidebar view={view} onNavigate={setView} account={account} />
      <main className="main">
        <header className="topbar">
          <div className="breadcrumb">
            <span>{area}</span>
            <span className="breadcrumb-divider">/</span>
            <strong>{title}</strong>
          </div>
          <div className="topbar-right">
            <span className="session-email">{account.email}</span>
            <button
              className="button button-quiet button-small"
              onClick={() => void onSignOutEverywhere()}
              title="Invalida la sesión en todos los navegadores y dispositivos"
              aria-label="Cerrar sesión en todos los dispositivos"
            >
              {/* En pantallas angostas se muestra el texto corto; el nombre accesible sigue completo. */}
              <span className="label-long">Cerrar sesión en todos los dispositivos</span>
              <span className="label-short">Salir de todos</span>
            </button>
            <button
              className="button button-secondary button-small"
              onClick={onSignOut}
            >
              <LogOut size={15} /> Cerrar sesión
            </button>
          </div>
        </header>
        <div className="content">
          {renderView()}
          {(view === 'templates' || view === 'carriers') && (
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
