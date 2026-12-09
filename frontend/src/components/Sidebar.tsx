import {
  Anchor,
  CircleHelp,
  FileCheck2,
  Layers2,
  Mail,
  ScrollText,
  Ship,
  Users,
} from 'lucide-react'
import type { Account, View } from '../types'

type Props = {
  view: View
  onNavigate: (view: View) => void
  account: Account
}

export function Sidebar({ view, onNavigate, account }: Props) {
  return (
    <aside className="sidebar">
      <div className="brand">
        <span className="brand-mark">
          <Anchor size={20} strokeWidth={2.2} />
        </span>
        <span>
          <strong>BL Validator</strong>
          <small>Gestión documental</small>
        </span>
      </div>
      <div className="workspace">
        <span className="workspace-icon" aria-hidden="true">
          {account.clientName.charAt(0).toUpperCase()}
        </span>
        <span className="workspace-copy">
          <strong>{account.clientName}</strong>
          <small>{account.role === 'ADMIN' ? 'Administrador' : 'Usuario'}</small>
        </span>
      </div>
      <div className="nav-heading">TRABAJO</div>
      <nav aria-label="Navegación principal" className="navigation">
        <button
          className={`nav-item ${view === 'processed' ? 'active' : ''}`}
          aria-current={view === 'processed' ? 'page' : undefined}
          onClick={() => onNavigate('processed')}
        >
          <FileCheck2 size={18} />
          <span>BL procesados</span>
        </button>
        <div className="nav-heading nav-heading-inner">CONFIGURACIÓN</div>
        <button
          className={`nav-item ${view === 'templates' ? 'active' : ''}`}
          aria-current={view === 'templates' ? 'page' : undefined}
          onClick={() => onNavigate('templates')}
        >
          <Layers2 size={18} />
          <span>Plantillas</span>
        </button>
        <button
          className={`nav-item ${view === 'carriers' ? 'active' : ''}`}
          aria-current={view === 'carriers' ? 'page' : undefined}
          onClick={() => onNavigate('carriers')}
        >
          <Ship size={18} />
          <span>Navieras</span>
        </button>
        {account.role === 'ADMIN' && (
          <button
            className={`nav-item ${view === 'mailboxes' ? 'active' : ''}`}
            aria-current={view === 'mailboxes' ? 'page' : undefined}
            onClick={() => onNavigate('mailboxes')}
          >
            <Mail size={18} />
            <span>Casillas</span>
          </button>
        )}
        {account.role === 'ADMIN' && (
          <button
            className={`nav-item ${view === 'users' ? 'active' : ''}`}
            aria-current={view === 'users' ? 'page' : undefined}
            onClick={() => onNavigate('users')}
          >
            <Users size={18} />
            <span>Usuarios</span>
          </button>
        )}
        {account.role === 'ADMIN' && (
          <button
            className={`nav-item ${view === 'audit' ? 'active' : ''}`}
            aria-current={view === 'audit' ? 'page' : undefined}
            onClick={() => onNavigate('audit')}
          >
            <ScrollText size={18} />
            <span>Auditoría</span>
          </button>
        )}
      </nav>
      <div className="sidebar-bottom">
        <div className="help-icon">
          <CircleHelp size={17} />
        </div>
        <div>
          <strong>Una base para tu equipo</strong>
          <span>
            Configurá las instrucciones que necesitás para revisar cada BL.
          </span>
        </div>
      </div>
    </aside>
  )
}
